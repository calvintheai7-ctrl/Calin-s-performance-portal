# Calvin the AI — Static Space

This folder contains the static frontend for a Hugging Face Static Space.

## Deploy
1. Open your private Space: https://huggingface.co/spaces/Calvin-the-ai/Calvin-the-ai
2. Open **Files** and upload this `index.html` to the repository root (not inside a subfolder).
3. Commit the file. Hugging Face will serve the static page.

## AI backend
A Static Space serves HTML/CSS/JavaScript only. It does not run the FastAPI/Ollama backend. The UI includes an optional backend URL field and calls `POST /v1/chat`; a separately hosted, secured backend must implement that API and allow the Space origin via CORS. Do not put credentials or private tokens in this file.

The frontend is a working interface preview, not a deployed AI model.
