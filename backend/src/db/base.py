# Import all models so Alembic autogenerate and metadata.create_all discover every table
from src.db.base_class import Base
from src.models.user import User  # noqa
from src.models.conversation import Conversation, Message  # noqa
from src.models.productivity import Note, Todo, Reminder  # noqa
from src.models.memory import Memory, Device  # noqa
from src.models.voice_identity import VoiceIdentityProfile  # noqa
from src.services.step_up_auth import StepUpAuthSession  # noqa
