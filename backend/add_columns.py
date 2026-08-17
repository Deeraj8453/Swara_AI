import asyncio
from sqlalchemy import text
from src.db.session import engine

async def add_columns():
    async with engine.begin() as conn:
        try:
            await conn.execute(text("ALTER TABLE users ADD COLUMN api_key VARCHAR(255);"))
        except Exception as e:
            print(e)
            
        try:
            await conn.execute(text("ALTER TABLE users ADD COLUMN tokens_used INTEGER DEFAULT 0;"))
        except Exception as e:
            print(e)
            
    print("Columns added.")

if __name__ == "__main__":
    asyncio.run(add_columns())
