from fastapi import APIRouter
from src.api.endpoints import (
    auth,
    users,
    health,
    chat,
    conversations,
    productivity,
    meeting,
    vision,
    interview,
    admin,
    memory,
    voice_identity,
    step_up_auth,
    device,
    payments,
)

api_router = APIRouter()
api_router.include_router(auth.router, prefix="/auth", tags=["auth"])
api_router.include_router(users.router, prefix="/users", tags=["users"])
api_router.include_router(health.router, prefix="/health", tags=["health"])
api_router.include_router(chat.router, prefix="/chat", tags=["chat"])
api_router.include_router(conversations.router, prefix="/conversations", tags=["conversations"])
api_router.include_router(productivity.router, prefix="/productivity", tags=["productivity"])
api_router.include_router(meeting.router, prefix="/meeting", tags=["meeting"])
api_router.include_router(vision.router, prefix="/vision", tags=["vision"])
api_router.include_router(interview.router, prefix="/interview", tags=["interview"])
api_router.include_router(admin.router, prefix="/admin", tags=["admin"])
api_router.include_router(memory.router, prefix="/memories", tags=["memory"])
api_router.include_router(voice_identity.router, prefix="/voice-identity", tags=["voice-identity"])
api_router.include_router(step_up_auth.router, prefix="/step-up-auth", tags=["step-up-auth"])
api_router.include_router(device.router, prefix="/devices", tags=["devices"])
api_router.include_router(payments.router, prefix="/payments", tags=["payments"])
