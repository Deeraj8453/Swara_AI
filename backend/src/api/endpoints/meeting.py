from fastapi import APIRouter
from pydantic import BaseModel

router = APIRouter()

class MeetingTranscript(BaseModel):
    transcript: str

class MeetingSummary(BaseModel):
    summary: str

@router.post("/summary", response_model=MeetingSummary)
async def summarize_meeting(transcript_in: MeetingTranscript):
    """
    In a real app, this would use a summarizer job.
    For this phase MVP, we'll just mock the output based on the transcript length.
    """
    if not transcript_in.transcript:
        return MeetingSummary(summary="No transcript provided.")
        
    return MeetingSummary(
        summary=f"Meeting Summary: Discussed key action items. (Length: {len(transcript_in.transcript)} chars)"
    )
