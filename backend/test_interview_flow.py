import pytest
from fastapi.testclient import TestClient
from src.main import app
import json
import os

# Mock the GEMINI_API_KEY so it doesn't fail on init
os.environ["GEMINI_API_KEY"] = "mock_key"

def test_mock_interview():
    # We will also need to mock generate_stream to return dummy tokens if it actually tries to call the API
    from src.ai.gemini_provider import GeminiProvider
    
    async def mock_generate_stream(*args, **kwargs):
        yield "That "
        yield "is "
        yield "correct."
        
    GeminiProvider.generate_stream = mock_generate_stream
    
    client = TestClient(app)
    
    # We will simulate a quick interview flow
    with client.websocket_connect("/api/v1/interview/ws/interview?session_id=test_123") as websocket:
        # 1. The server should send the first token stream which is the question
        full_response = ""
        while True:
            data = websocket.receive_text()
            msg = json.loads(data)
            if msg["type"] == "token":
                full_response += msg["content"]
            elif msg["type"] == "message_end":
                break
                
        print("\n[AI Interviewer]:", full_response)
        
        # 2. We answer the question
        my_answer = "I would use a hash map to store the elements and look them up in O(1) time."
        print("\n[User]:", my_answer)
        websocket.send_text(json.dumps({"type": "user_message", "content": my_answer}))
        
        # 3. The server should evaluate and ask next
        full_response_2 = ""
        while True:
            data = websocket.receive_text()
            msg = json.loads(data)
            if msg["type"] == "token":
                full_response_2 += msg["content"]
            elif msg["type"] == "message_end":
                break
                
        print("\n[AI Interviewer]:", full_response_2)

if __name__ == "__main__":
    test_mock_interview()
