import asyncio
from src.ai.tools.registry import registry

async def main():
    print("--- Testing API Builder Tool ---")
    api_tool = registry.get_tool("api_builder")
    res1 = await api_tool.execute(feature_name="payments", fields=["amount: float", "currency: str", "status: str"])
    print(res1)
    
    print("\n--- Testing SQL Assistant Tool ---")
    sql_tool = registry.get_tool("sql_assistant")
    res2 = await sql_tool.execute(action="get_schema")
    print(res2)
    
    print("\n--- Testing GitHub Tool (mocking env token) ---")
    github_tool = registry.get_tool("github_assistant")
    res3 = await github_tool.execute(action="read_file", repo="octocat/Hello-World", file_path="README")
    print(res3)
    
if __name__ == "__main__":
    asyncio.run(main())
