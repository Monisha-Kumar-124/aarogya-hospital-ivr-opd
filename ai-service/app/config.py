from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    internal_service_key: str = "dev-internal-service-key-change-me-2026"
    backend_url: str = "http://backend:8080"
    ollama_base_url: str = "http://ollama:11434"
    ollama_model: str = "qwen3:4b"
    chroma_host: str = "chromadb"
    chroma_port: int = 8000
    embedding_model: str = "intfloat/multilingual-e5-base"
    whisper_model: str = "large-v3-turbo"
    whisper_compute_type: str = "int8"
    whisper_cpu_threads: int = 4
    whisper_cache_dir: str = "/models/whisper"
    tts_en_voice: str = "en-IN-NeerjaNeural"
    tts_ta_voice: str = "ta-IN-PallaviNeural"
    tts_speech_rate: str = "+8%"
    tts_tempo_factor: float = 1.08
    datasets_dir: str = "/datasets"
    eval_results_dir: str = "/datasets/eval_results"
    auto_ingest_kb: bool = True
    preload_models: bool = True

    class Config:
        env_file = ".env"
        extra = "ignore"


settings = Settings()
