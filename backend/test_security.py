import asyncio
import httpx

async def test_security():
    async with httpx.AsyncClient(base_url="http://127.0.0.1:8000") as client:
        # 1. Test Security Headers
        print("Testing Security Headers...")
        response = await client.get("/api/v1/health")
        
        headers = response.headers
        print("Headers received:")
        for k, v in headers.items():
            print(f"  {k}: {v}")
            
        assert headers.get("strict-transport-security") == "max-age=31536000; includeSubDomains"
        assert headers.get("x-content-type-options") == "nosniff"
        assert headers.get("x-frame-options") == "DENY"
        print("[OK] Security Headers present.")
        
        # 2. Test Rate Limiting on /api/v1/users/register (limit is 3 per minute)
        print("\nTesting Rate Limiter on /register...")
        for i in range(5):
            res = await client.post("/api/v1/users/register", json={
                "email": f"test_{i}@example.com",
                "password": "password123",
                "full_name": f"Test User {i}"
            })
            print(f"Request {i+1}: Status {res.status_code}")
            if i >= 3:
                assert res.status_code == 429, f"Expected 429, got {res.status_code}"
                print("[OK] Rate Limit enforced!")
                break
                
if __name__ == "__main__":
    asyncio.run(test_security())
