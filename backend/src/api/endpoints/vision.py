from fastapi import APIRouter, HTTPException, UploadFile, File
from pydantic import BaseModel
import base64
import pypdf
from src.core.config import settings
from src.ai.gemini_provider import GeminiProvider

router = APIRouter()


class ImageAnalyzeRequest(BaseModel):
    image_base64: str
    prompt: str = "Describe this image in detail."


@router.post("/analyze")
async def analyze_image(request: ImageAnalyzeRequest):
    provider = GeminiProvider()
    if not getattr(provider, "is_configured", settings.is_ai_configured):
        raise HTTPException(
            status_code=503,
            detail="Image analysis requires an external Gemini API key (unavailable in demo mode without GEMINI_API_KEY).",
        )
    if not provider.vision_capable:
        raise HTTPException(status_code=400, detail="Configured LLM provider does not support vision.")

    try:
        image_bytes = base64.b64decode(request.image_base64)
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid base64 image data.")

    try:
        generator = provider.generate_stream(
            system_prompt="You are a helpful AI assistant with vision capabilities.",
            chat_history=[],
            user_input=request.prompt,
            image_bytes=image_bytes,
        )
        full_text = ""
        async for chunk in generator:
            full_text += chunk
        return {"description": full_text}
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))


@router.post("/pdf")
async def extract_pdf_text(file: UploadFile = File(...)):
    if not file.filename or not file.filename.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="File must be a PDF.")

    try:
        pdf_reader = pypdf.PdfReader(file.file)
        text = ""
        for page in pdf_reader.pages:
            page_text = page.extract_text()
            if page_text:
                text += page_text + "\n"
        return {"extracted_text": text}
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to process PDF: {str(e)}")
