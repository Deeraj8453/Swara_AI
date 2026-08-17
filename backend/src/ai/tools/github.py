from typing import Any, Dict
from src.ai.tools.base import BaseTool
import httpx
import os

class GitHubTool(BaseTool):
    """
    Reads a file from a GitHub repository or posts a PR comment.
    """
    
    @property
    def name(self) -> str:
        return "github_assistant"
        
    @property
    def description(self) -> str:
        return "Reads file content from a GitHub repository or posts a comment on a PR."
        
    @property
    def schema(self) -> Dict[str, Any]:
        return {
            "type": "object",
            "properties": {
                "action": {
                    "type": "string",
                    "description": "The action to perform: 'read_file' or 'post_comment'."
                },
                "repo": {
                    "type": "string",
                    "description": "The repository in 'owner/repo' format."
                },
                "file_path": {
                    "type": "string",
                    "description": "The path to the file in the repository (if action is 'read_file')."
                },
                "pr_number": {
                    "type": "integer",
                    "description": "The PR number to comment on (if action is 'post_comment')."
                },
                "comment": {
                    "type": "string",
                    "description": "The content of the comment (if action is 'post_comment')."
                }
            },
            "required": ["action", "repo"]
        }
        
    async def execute(self, **kwargs) -> str:
        action = kwargs.get("action")
        repo = kwargs.get("repo")
        token = os.getenv("GITHUB_TOKEN")
        
        if not token:
            return "[Error: GITHUB_TOKEN is not set in environment]"
            
        headers = {
            "Authorization": f"token {token}",
            "Accept": "application/vnd.github.v3+json"
        }
        
        async with httpx.AsyncClient() as client:
            if action == "read_file":
                file_path = kwargs.get("file_path")
                if not file_path:
                    return "[Error: file_path is required for read_file action]"
                    
                url = f"https://api.github.com/repos/{repo}/contents/{file_path}"
                response = await client.get(url, headers=headers)
                
                if response.status_code == 200:
                    data = response.json()
                    if data.get("encoding") == "base64":
                        import base64
                        content = base64.b64decode(data["content"]).decode("utf-8")
                        return f"[Source: GitHub]\n{content}"
                    return f"[Source: GitHub]\nFile found but encoding {data.get('encoding')} is not supported."
                return f"[Error: GitHub API returned {response.status_code} - {response.text}]"
                
            elif action == "post_comment":
                pr_number = kwargs.get("pr_number")
                comment = kwargs.get("comment")
                if not pr_number or not comment:
                    return "[Error: pr_number and comment are required for post_comment action]"
                    
                url = f"https://api.github.com/repos/{repo}/issues/{pr_number}/comments"
                response = await client.post(url, headers=headers, json={"body": comment})
                
                if response.status_code == 201:
                    return f"[Source: GitHub]\nSuccessfully posted comment on PR #{pr_number}."
                return f"[Error: GitHub API returned {response.status_code} - {response.text}]"
                
            else:
                return f"[Error: Unknown action '{action}']"
