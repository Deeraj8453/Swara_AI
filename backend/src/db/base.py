# Import all the models, so that Base has them before being
# imported by Alembic
from src.db.base_class import Base
from src.models.user import User
from src.models.conversation import Conversation, Message
from src.models.productivity import Note, Todo, Reminder # noqa
