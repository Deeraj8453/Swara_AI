import os
from typing import Any, Dict
from src.ai.tools.base import BaseTool

class APIBuilderTool(BaseTool):
    """
    Scaffolds a FastAPI route, schema, and test file based on a description.
    """
    
    @property
    def name(self) -> str:
        return "api_builder"
        
    @property
    def description(self) -> str:
        return "Scaffolds a FastAPI route, schema, and test file. Give it a feature name and a brief description."
        
    @property
    def schema(self) -> Dict[str, Any]:
        return {
            "type": "object",
            "properties": {
                "feature_name": {
                    "type": "string",
                    "description": "The name of the feature (e.g., 'bookmarks', 'payments'). Used for filenames."
                },
                "fields": {
                    "type": "array",
                    "items": {"type": "string"},
                    "description": "List of fields for the schema (e.g., 'title: str', 'amount: float')."
                }
            },
            "required": ["feature_name", "fields"]
        }
        
    async def execute(self, **kwargs) -> str:
        feature_name = kwargs.get("feature_name")
        fields = kwargs.get("fields", [])
        
        if not feature_name or not fields:
            return "[Error: feature_name and fields are required]"
            
        # Ensure filenames are safe
        feature_name = feature_name.lower().replace(" ", "_").replace("-", "_")
        
        # Paths
        base_dir = os.path.dirname(os.path.dirname(os.path.dirname(__file__))) # points to src
        schema_path = os.path.join(base_dir, "schemas", f"{feature_name}.py")
        endpoint_path = os.path.join(base_dir, "api", "endpoints", f"{feature_name}.py")
        test_path = os.path.join(os.path.dirname(base_dir), "tests", f"test_{feature_name}.py")
        
        try:
            # 1. Write Schema
            schema_content = f"from pydantic import BaseModel, ConfigDict\nfrom typing import Optional\n\nclass {feature_name.capitalize()}Create(BaseModel):\n"
            for field in fields:
                schema_content += f"    {field}\n"
            schema_content += f"\nclass {feature_name.capitalize()}Response({feature_name.capitalize()}Create):\n    id: str\n    model_config = ConfigDict(from_attributes=True)\n"
            
            with open(schema_path, "w") as f:
                f.write(schema_content)
                
            # 2. Write Endpoint
            endpoint_content = f"""from fastapi import APIRouter
from src.schemas.{feature_name} import {feature_name.capitalize()}Create, {feature_name.capitalize()}Response

router = APIRouter()

@router.post("/", response_model={feature_name.capitalize()}Response)
async def create_{feature_name}(data: {feature_name.capitalize()}Create):
    # TODO: Implement DB logic
    return {feature_name.capitalize()}Response(id="dummy_id", **data.model_dump())
"""
            
            with open(endpoint_path, "w") as f:
                f.write(endpoint_content)
                
            # 3. Write Test
            test_content = f"""import pytest
from httpx import AsyncClient, ASGITransport
from src.main import app

@pytest.mark.asyncio
async def test_create_{feature_name}():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        response = await ac.post("/api/v1/{feature_name}/", json={{}}) # Add dummy payload here
        # assert response.status_code == 200
"""
            with open(test_path, "w") as f:
                f.write(test_content)
                
            return f"[Source: API Builder]\nSuccessfully scaffolded {feature_name}:\n- {schema_path}\n- {endpoint_path}\n- {test_path}"
            
        except Exception as e:
            return f"[Error: Failed to build API: {str(e)}]"
