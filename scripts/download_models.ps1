# ==============================================================================
# Model Download Helper — Windows PowerShell (Docker Desktop)
# Models are ALSO downloaded automatically on first `docker compose up -d`.
# Run this script from the project root after starting Docker Desktop.
# ==============================================================================

$ErrorActionPreference = "Stop"
$OllamaModel = if ($env:OLLAMA_MODEL) { $env:OLLAMA_MODEL } else { "qwen3:4b" }
$EmbeddingModel = if ($env:EMBEDDING_MODEL) { $env:EMBEDDING_MODEL } else { "intfloat/multilingual-e5-base" }
$WhisperModel = if ($env:WHISPER_MODEL) { $env:WHISPER_MODEL } else { "large-v3-turbo" }

Write-Host "1) Pulling Ollama LLM model: $OllamaModel" -ForegroundColor Cyan
docker compose exec -T ollama ollama pull $OllamaModel

Write-Host "2) Pre-loading embedding model into hf_cache: $EmbeddingModel" -ForegroundColor Cyan
docker compose exec -T ai-service python3 -c "from app.rag.embeddings import get_embedding_model; get_embedding_model(); print('Embeddings ready')"

Write-Host "3) Pre-loading faster-whisper model into whisper_cache: $WhisperModel" -ForegroundColor Cyan
docker compose exec -T ai-service python3 -c "from app.speech.asr import get_whisper_model; get_whisper_model(); print('Whisper ready')"

Write-Host "4) Ingesting hospital knowledge base into ChromaDB" -ForegroundColor Cyan
docker compose exec -T ai-service python3 -c "from app.rag.ingestion import ingest_knowledge_base; print(ingest_knowledge_base(True))"

Write-Host "All models ready!" -ForegroundColor Green
