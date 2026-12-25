"""FastAPI AI, RAG, Speech, IVR & Security Service Entrypoint."""

from __future__ import annotations

import asyncio
import json
import logging
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from app.assistant.admin_assistant import handle_admin_chat
from app.config import settings
from app.ivr.dialogue_engine import clear_call_context, process_ivr_turn
from app.llm.ollama_client import ollama_health
from app.rag.embeddings import embedding_status
from app.rag.ingestion import ingest_knowledge_base, list_indexed_documents
from app.rag.retriever import retrieve_secure
from app.security.ivr_security_classifier import classifier_status, get_security_classifier
from app.speech.asr import asr_status, transcribe_bytes
from app.speech.tts import prewarm_common_phrases, synthesize_speech

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
logger = logging.getLogger("ai-service")


def verify_internal_key(x_internal_service_key: str | None = Header(default=None)) -> None:
    if not x_internal_service_key or x_internal_service_key != settings.internal_service_key:
        raise HTTPException(status_code=401, detail="Invalid internal service key")


@asynccontextmanager
async def lifespan(app: FastAPI):
    from app import backend_client
    from app.llm.ollama_client import close_client as close_ollama, warmup_ollama
    from app.rag.embeddings import get_embedding_model
    from app.speech.asr import get_whisper_model

    # Auto-ingest hospital KB into ChromaDB on startup (non-blocking retry if Chroma is warming up)
    if settings.auto_ingest_kb:
        async def _bg_ingest():
            for attempt in range(1, 10):
                try:
                    await asyncio.to_thread(ingest_knowledge_base, True)
                    return
                except Exception as exc:
                    logger.warning("Startup KB ingestion attempt %d failed: %s", attempt, exc)
                    await asyncio.sleep(4)
        asyncio.create_task(_bg_ingest())

    if settings.preload_models:
        async def _bg_preload():
            try:
                await asyncio.to_thread(get_embedding_model)
            except Exception as exc:
                logger.warning("Embedding preload failed: %s", exc)
            try:
                await asyncio.to_thread(get_security_classifier)
            except Exception as exc:
                logger.warning("IVR security classifier preload failed: %s", exc)
            try:
                await asyncio.to_thread(get_whisper_model)
            except Exception as exc:
                logger.warning("Whisper preload failed: %s", exc)
            await warmup_ollama()
            await prewarm_common_phrases()
        asyncio.create_task(_bg_preload())

    yield

    await backend_client.close_client()
    await close_ollama()


app = FastAPI(title="Hospital AI / RAG / Speech Service", version="1.0.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"])


class IngestRequest(BaseModel):
    include_security_test_docs: bool = True


class RagQueryRequest(BaseModel):
    query: str
    top_k: int = 4
    include_security_test_doc: str | None = None


class AssistantChatRequest(BaseModel):
    message: str
    conversation_id: str = "default"
    username: str = "admin"
    role: str = "HOSPITAL_ADMIN"


class TtsRequest(BaseModel):
    text: str
    language: str = "en"


@app.get("/health")
async def health() -> dict[str, Any]:
    ol = await ollama_health()
    return {
        "status": "UP",
        "service": "hospital-ai-service",
        "ollama": ol,
        "embedding": embedding_status(),
        "ivrSecurityClassifier": classifier_status(),
        "asr": asr_status(),
        "chroma": f"{settings.chroma_host}:{settings.chroma_port}",
    }


@app.post("/ai/rag/ingest", dependencies=[Depends(verify_internal_key)])
async def rag_ingest(req: IngestRequest) -> dict[str, Any]:
    return await asyncio.to_thread(ingest_knowledge_base, req.include_security_test_docs)


@app.get("/ai/rag/documents", dependencies=[Depends(verify_internal_key)])
async def rag_documents(x_verified_role: str | None = Header(default="HOSPITAL_ADMIN")) -> dict[str, Any]:
    docs = list_indexed_documents(x_verified_role)
    return {"count": len(docs), "documents": docs}


@app.post("/ai/rag/query", dependencies=[Depends(verify_internal_key)])
async def rag_query(
    req: RagQueryRequest,
    x_verified_username: str | None = Header(default="admin"),
    x_verified_role: str | None = Header(default="RECEPTIONIST"),
) -> dict[str, Any]:
    return await retrieve_secure(
        query=req.query,
        username=x_verified_username or "admin",
        role=x_verified_role or "RECEPTIONIST",
        top_k=req.top_k,
        include_security_test_doc=req.include_security_test_doc,
    )


@app.post("/ai/assistant/chat", dependencies=[Depends(verify_internal_key)])
async def assistant_chat(
    req: AssistantChatRequest,
    x_verified_username: str | None = Header(default=None),
    x_verified_role: str | None = Header(default=None),
) -> dict[str, Any]:
    return await handle_admin_chat(
        message=req.message,
        conversation_id=req.conversation_id,
        username=x_verified_username or req.username,
        role=x_verified_role or req.role,
    )


@app.post("/ai/ivr/turn", dependencies=[Depends(verify_internal_key)])
async def ivr_turn(payload: dict[str, Any]) -> dict[str, Any]:
    return await process_ivr_turn(payload)


@app.delete("/ai/ivr/context/{call_sid}", dependencies=[Depends(verify_internal_key)])
async def ivr_clear_context(call_sid: str) -> dict[str, Any]:
    cleared = clear_call_context(call_sid)
    return {"callSid": call_sid, "cleared": cleared}


@app.post("/ai/speech/asr", dependencies=[Depends(verify_internal_key)])
async def speech_asr(
    file: UploadFile = File(...),
    language: str = Form("auto"),
) -> dict[str, Any]:
    data = await file.read()
    suffix = Path(file.filename or "audio.webm").suffix or ".webm"
    try:
        return await asyncio.to_thread(transcribe_bytes, data, suffix, language)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"ASR failed: {exc}")


@app.post("/ai/speech/tts", dependencies=[Depends(verify_internal_key)])
async def speech_tts(req: TtsRequest) -> dict[str, Any]:
    return await synthesize_speech(req.text, req.language)


@app.post("/ai/security/self-test", dependencies=[Depends(verify_internal_key)])
async def security_self_test(
    x_verified_username: str | None = Header(default="auditor"),
    x_verified_role: str | None = Header(default="SECURITY_AUDITOR"),
) -> dict[str, Any]:
    from app.evaluation.eval_rag_security import run_security_benchmark

    return await run_security_benchmark(save_file=True, actor=x_verified_username or "auditor")
