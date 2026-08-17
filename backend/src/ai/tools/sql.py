from typing import Any, Dict
from src.ai.tools.base import BaseTool
from sqlalchemy import inspect
from src.db.session import engine

class SQLAssistantTool(BaseTool):
    """
    Reads the actual database schema to generate context-aware SQL queries.
    """
    
    @property
    def name(self) -> str:
        return "sql_assistant"
        
    @property
    def description(self) -> str:
        return "Retrieves the database schema (tables and columns) so you can generate accurate SQL queries."
        
    @property
    def schema(self) -> Dict[str, Any]:
        return {
            "type": "object",
            "properties": {
                "action": {
                    "type": "string",
                    "description": "Always pass 'get_schema'."
                }
            },
            "required": ["action"]
        }
        
    async def execute(self, **kwargs) -> str:
        try:
            # We must run synchronous inspect in a sync wrapper or using run_sync if it's an AsyncEngine.
            # Assuming `engine` from src.db.session is an AsyncEngine.
            def get_schema_sync(connection):
                inspector = inspect(connection)
                schema_info = []
                for table_name in inspector.get_table_names():
                    columns = inspector.get_columns(table_name)
                    col_info = ", ".join([f"{col['name']} ({col['type']})" for col in columns])
                    schema_info.append(f"Table '{table_name}': {col_info}")
                return "\n".join(schema_info)
            
            async with engine.connect() as conn:
                schema_text = await conn.run_sync(get_schema_sync)
                
            return f"[Source: Database Schema]\n{schema_text}"
            
        except Exception as e:
            return f"[Error: Failed to retrieve schema: {str(e)}]"
