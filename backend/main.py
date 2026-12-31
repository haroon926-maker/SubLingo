import os, re, time, sqlite3, uuid, requests
from typing import Optional
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from youtube_transcript_api import YouTubeTranscriptApi

app = FastAPI(title="SubLingo API", version="1.0")
DB = os.getenv("SUBLINGO_DB", "sublingo_jobs.db")
TRANSLATE_URL = os.getenv("TRANSLATE_URL", "https://libretranslate.com/translate")
TRANSLATE_API_KEY = os.getenv("TRANSLATE_API_KEY", "")  # Optional server-side key; never put it in the Android app.

def db():
    c = sqlite3.connect(DB)
    c.execute("CREATE TABLE IF NOT EXISTS jobs (id TEXT PRIMARY KEY, payload TEXT, status TEXT, result TEXT, updated REAL)")
    return c

def video_id(url: str) -> str:
    m = re.search(r"(?:v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})", url)
    if not m: raise HTTPException(400, "Invalid YouTube URL")
    return m.group(1)

@app.get("/health")
def health():
    return {"status": "ok"}

@app.get("/video")
def get_video(url: str):
    vid = video_id(url)
    r = requests.get("https://www.youtube.com/oembed", params={"url": f"https://www.youtube.com/watch?v={vid}", "format": "json"}, timeout=15)
    if r.status_code != 200: raise HTTPException(r.status_code, "Could not fetch video information")
    d = r.json()
    return {"videoId": vid, "title": d.get("title"), "channel": d.get("author_name"),
            "thumbnail": f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg"}

@app.get("/transcript")
def transcript(url: str, language: str = "en"):
    vid = video_id(url)
    try:
        rows = YouTubeTranscriptApi.get_transcript(vid, languages=[language])
        return {"videoId": vid, "language": language, "segments": rows}
    except Exception as e:
        raise HTTPException(422, f"Transcript unavailable: {str(e)[:240]}")

class TranslateRequest(BaseModel):
    text: str
    source: str = "auto"
    target: str
    job_id: Optional[str] = None

@app.post("/translate")
def translate(req: TranslateRequest):
    # Chunking avoids oversized requests. Retry-After is respected on HTTP 429.
    chunks = [req.text[i:i+3500] for i in range(0, len(req.text), 3500)]
    out = []
    for chunk in chunks:
        payload = {"q": chunk, "source": req.source, "target": req.target, "format": "text"}
        if TRANSLATE_API_KEY: payload["api_key"] = TRANSLATE_API_KEY
        for attempt in range(5):
            try:
                r = requests.post(TRANSLATE_URL, json=payload, timeout=60)
                if r.status_code == 429:
                    wait = int(r.headers.get("Retry-After", min(60, 2 ** (attempt + 1))))
                    time.sleep(max(1, min(wait, 120)))
                    continue
                r.raise_for_status()
                out.append(r.json()["translatedText"])
                break
            except requests.RequestException:
                if attempt == 4: raise HTTPException(503, "Translation provider temporarily unavailable; retry later.")
                time.sleep(min(60, 2 ** (attempt + 1)))
        else:
            raise HTTPException(429, "Translation provider rate limit; retry later.")
    return {"translatedText": "\n".join(out), "chunks": len(chunks)}

@app.post("/jobs")
def create_job(payload: dict):
    jid = str(uuid.uuid4())
    c = db()
    c.execute("INSERT INTO jobs VALUES (?, ?, ?, ?, ?)", (jid, str(payload), "queued", "", time.time()))
    c.commit(); c.close()
    return {"jobId": jid, "status": "queued"}

@app.get("/jobs/{job_id}")
def job_status(job_id: str):
    c = db(); row = c.execute("SELECT status, result, updated FROM jobs WHERE id=?", (job_id,)).fetchone(); c.close()
    if not row: raise HTTPException(404, "Job not found")
    return {"jobId": job_id, "status": row[0], "result": row[1], "updated": row[2]}
