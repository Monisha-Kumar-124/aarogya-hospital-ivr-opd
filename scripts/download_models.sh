#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Model Download Helper — Linux / macOS
# Models are ALSO downloaded automatically on first `docker compose up -d`.
# Use this script to pre-warm or refresh weights manually inside Docker volumes.
# ==============================================================================

OLLAMA_MODEL="${OLLAMA_MODEL:-qwen3:4b}"
EMBEDDING_MODEL="${EMBEDDING_MODEL:-intfloat/multilingual-e5-base}"
WHISPER_MODEL="${WHISPER_MODEL:-large-v3-turbo}"

echo "1) Pulling Ollama LLM model: ${OLLAMA_MODEL}"
docker compose exec -T ollama ollama pull "${OLLAMA_MODEL}"

echo "2) Pre-loading embedding model into hf_cache: ${EMBEDDING_MODEL}"
docker compose exec -T ai-service python3 -c "from app.rag.embeddings import get_embedding_model; get_embedding_model(); print('Embeddings ready')"

echo "3) Pre-loading faster-whisper model into whisper_cache: ${WHISPER_MODEL}"
docker compose exec -T ai-service python3 -c "from app.speech.asr import get_whisper_model; get_whisper_model(); print('Whisper ready')"

echo "4) Ingesting hospital knowledge base into ChromaDB"
docker compose exec -T ai-service python3 -c "from app.rag.ingestion import ingest_knowledge_base; print(ingest_knowledge_base(True))"

echo "All models ready."
