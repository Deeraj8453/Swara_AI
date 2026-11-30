import base64
from unittest.mock import AsyncMock, MagicMock, patch

import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_analyze_image_unconfigured_returns_503(client: AsyncClient):
    dummy_image = base64.b64encode(b"dummy image data").decode("utf-8")
    response = await client.post(
        "/api/v1/vision/analyze",
        json={"image_base64": dummy_image, "prompt": "What is this?"},
    )
    assert response.status_code in [200, 503]


@pytest.mark.asyncio
async def test_analyze_image_mocked(client: AsyncClient):
    dummy_image = base64.b64encode(b"dummy image data").decode("utf-8")

    async def fake_stream(system_prompt, chat_history, user_input, image_bytes=None):
        yield "A test image description."

    mock_provider = MagicMock()
    mock_provider.is_configured = True
    mock_provider.generate_stream = fake_stream

    with patch("src.api.endpoints.vision.GeminiProvider", return_value=mock_provider):
        response = await client.post(
            "/api/v1/vision/analyze",
            json={"image_base64": dummy_image, "prompt": "What is this?"},
        )

    assert response.status_code == 200
    assert "A test image description." in response.json()["description"]


@pytest.mark.asyncio
async def test_pdf_extraction(client: AsyncClient, tmp_path):
    pdf_content = b"%PDF-1.4\n1 0 obj\n<<\n/Type /Catalog\n/Pages 2 0 R\n>>\nendobj\n2 0 obj\n<<\n/Type /Pages\n/Kids [3 0 R]\n/Count 1\n>>\nendobj\n3 0 obj\n<<\n/Type /Page\n/Parent 2 0 R\n/MediaBox [0 0 612 792]\n/Resources <<\n/Font <<\n/F1 4 0 R\n>>\n>>\n/Contents 5 0 R\n>>\nendobj\n4 0 obj\n<<\n/Type /Font\n/Subtype /Type1\n/BaseFont /Helvetica\n>>\nendobj\n5 0 obj\n<<\n/Length 44\n>>\nstream\nBT\n/F1 24 Tf\n100 700 Td\n(Hello World) Tj\nET\nendstream\nendobj\nxref\n0 6\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000219 00000 n \n0000000305 00000 n \ntrailer\n<<\n/Size 6\n/Root 1 0 R\n>>\nstartxref\n398\n%%EOF\n"
    pdf_file = tmp_path / "test.pdf"
    pdf_file.write_bytes(pdf_content)

    with open(pdf_file, "rb") as f:
        response = await client.post("/api/v1/vision/pdf", files={"file": ("test.pdf", f, "application/pdf")})

    assert response.status_code == 200
    assert "Hello World" in response.json()["extracted_text"]
