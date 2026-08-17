from fastapi import APIRouter, Depends, HTTPException, UploadFile, File
from src.ai.gemini_provider import GeminiProvider
from pydantic import BaseModel
import PyPDF2
import base64

router = APIRouter()

class ImageAnalyzeRequest(BaseModel):
    image_base64: str
    prompt: str = "Describe this image in detail."

@router.post("/analyze")
async def analyze_image(request: ImageAnalyzeRequest):
    provider = GeminiProvider()
    if not provider.vision_capable:
        raise HTTPException(status_code=400, detail="Configured LLM provider does not support vision.")
    
    try:
        image_bytes = base64.b64decode(request.image_base64)
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid base64 image data.")
        
    try:
        # We will collect the stream and return it as a single string for this simple API
        generator = provider.generate_stream(
            system_prompt="You are a helpful AI assistant with vision capabilities.",
            chat_history=[],
            user_input=request.prompt,
            image_bytes=image_bytes
        )
        
        full_text = ""
        async for chunk in generator:
            full_text += chunk
            
        return {"description": full_text}
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@router.post("/pdf")
async def extract_pdf_text(file: UploadFile = File(...)):
    if not file.filename.endswith('.pdf'):
        raise HTTPException(status_code=400, detail="File must be a PDF.")
    
    try:
        pdf_reader = PyPDF2.PdfReader(file.file)
        text = ""
        for page in pdf_reader.pages:
            page_text = page.extract_text()
            if page_text:
                text += page_text + "\n"
        
        return {"extracted_text": text}
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to process PDF: {str(e)}")
