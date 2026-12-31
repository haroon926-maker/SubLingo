# SubLingo API

Run locally:
```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000
```
Endpoints: `/health`, `/video?url=...`, `/transcript?url=...&language=en`, `/translate`.

Important:
- This is a starter backend, not a deployed unlimited service.
- Set `TRANSLATE_URL` to a translation provider you are authorized to use. The default public LibreTranslate endpoint may rate-limit or be unavailable.
- Keep any provider key on the server only, never in the Android APK.
- YouTube transcript fetching only works when captions are available and accessible. It does not create speech transcripts for videos with no captions.
- SQLite job persistence is a foundation; production long-running jobs need a durable queue/worker and persistent database.
