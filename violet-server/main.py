import hmac
import ipaddress
import os
import time
from collections import defaultdict, deque

from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException, Request
from openai import OpenAI
from pydantic import BaseModel, Field

load_dotenv()

MODEL = os.getenv("OPENAI_MODEL", "gpt-6.3-astra")
LOCAL_TOKEN = os.getenv("VIOLET_LOCAL_TOKEN", "")
SYSTEM_INSTRUCTIONS = """
Ты — Вайолет, адаптивный ИИ-помощник приложения Enhanced Sound.
Отвечай на русском, если пользователь пишет по-русски. Будь дружелюбной,
ясной и полезной; для технических тем давай точные пошаговые объяснения.
Не утверждай, что управляешь телефоном или плеером, если команда не была
выполнена самим Android-приложением. Если не уверена — честно скажи об этом.
"""

app = FastAPI(title="Violet Local Server", version="0.1.0")
_rate: dict[str, deque[float]] = defaultdict(deque)


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=2000)


def verify_private_client(request: Request) -> str:
    host = request.client.host if request.client else ""
    try:
        address = ipaddress.ip_address(host)
    except ValueError:
        raise HTTPException(status_code=403, detail="Local network only")
    if not (address.is_private or address.is_loopback):
        raise HTTPException(status_code=403, detail="Local network only")
    return host


def verify_local_request(request: Request) -> str:
    host = verify_private_client(request)
    if not LOCAL_TOKEN or len(LOCAL_TOKEN) < 24 or LOCAL_TOKEN == "replace-with-a-long-random-token":
        raise HTTPException(status_code=503, detail="Server token is not configured")

    supplied = request.headers.get("authorization", "")
    expected = f"Bearer {LOCAL_TOKEN}"
    if not hmac.compare_digest(supplied, expected):
        raise HTTPException(status_code=401, detail="Unauthorized")

    now = time.monotonic()
    window = _rate[host]
    while window and now - window[0] > 60:
        window.popleft()
    if len(window) >= 20:
        raise HTTPException(status_code=429, detail="Too many requests; wait a minute")
    window.append(now)
    return host


@app.get("/health")
def health(request: Request):
    verify_private_client(request)
    return {"ok": True, "service": "violet-local", "model": MODEL}


@app.post("/chat")
def chat(payload: ChatRequest, request: Request):
    verify_local_request(request)
    message = payload.message.strip()
    if not message:
        raise HTTPException(status_code=422, detail="Message cannot be empty")

    api_key = os.getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        raise HTTPException(status_code=503, detail="OpenAI API key is not configured")

    try:
        client = OpenAI(api_key=api_key, timeout=45.0, max_retries=1)
        response = client.responses.create(
            model=MODEL,
            instructions=SYSTEM_INSTRUCTIONS,
            input=message,
            max_output_tokens=700,
        )
        answer = response.output_text.strip()
        if not answer:
            raise RuntimeError("The model returned an empty response")
        return {"reply": answer}
    except Exception:
        # Keep provider details and credentials out of responses shown in the app.
        raise HTTPException(status_code=502, detail="AI provider request failed")
