from typing import Any, List, Optional
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from pydantic import BaseModel, Field
import uuid
from datetime import datetime, timezone

from src.api.deps import get_current_user
from src.db.session import get_db
from src.models.user import User
from src.models.memory import Device

router = APIRouter()

class DeviceRegister(BaseModel):
    device_id: str = Field(..., min_length=1, max_length=255)
    device_name: Optional[str] = None
    platform: Optional[str] = None
    app_version: Optional[str] = None
    os_version: Optional[str] = None

class DeviceUpdate(BaseModel):
    device_name: Optional[str] = None
    is_trusted: Optional[bool] = None

class DeviceResponse(BaseModel):
    id: uuid.UUID
    device_id: str
    device_name: Optional[str] = None
    platform: Optional[str] = None
    app_version: Optional[str] = None
    os_version: Optional[str] = None
    is_trusted: bool
    is_revoked: bool
    last_seen_at: Optional[datetime] = None
    registered_at: datetime
    revoked_at: Optional[datetime] = None
    is_current: bool = False

    class Config:
        from_attributes = True

class DeviceListResponse(BaseModel):
    devices: List[DeviceResponse]

class RevokeResponse(BaseModel):
    message: str

def _device_to_response(device: Device, current_device_id: Optional[str] = None) -> DeviceResponse:
    return DeviceResponse(
        id=device.id,
        device_id=device.device_id,
        device_name=device.device_name,
        platform=device.platform,
        app_version=device.app_version,
        os_version=device.os_version,
        is_trusted=device.is_trusted,
        is_revoked=device.is_revoked,
        last_seen_at=device.last_seen_at,
        registered_at=device.registered_at,
        revoked_at=device.revoked_at,
        is_current=(device.device_id == current_device_id) if current_device_id else False
    )

@router.post("/register", response_model=DeviceResponse, status_code=status.HTTP_201_CREATED)
async def register_device(
    *,
    db: AsyncSession = Depends(get_db),
    device_in: DeviceRegister,
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Register a new device for the current user.
    """
    # Check if device already exists
    from sqlalchemy.future import select
    stmt = select(Device).where(
        Device.device_id == device_in.device_id
    )
    result = await db.execute(stmt)
    existing = result.scalar_one_or_none()
    
    if existing:
        # Update existing device
        existing.user_id = current_user.id
        existing.device_name = device_in.device_name or existing.device_name
        existing.platform = device_in.platform or existing.platform
        existing.app_version = device_in.app_version or existing.app_version
        existing.os_version = device_in.os_version or existing.os_version
        existing.is_revoked = False
        existing.revoked_at = None
        existing.last_seen_at = datetime.now(timezone.utc)
        await db.commit()
        await db.refresh(existing)
        return _device_to_response(existing, device_in.device_id)
    
    # Create new device
    device = Device(
        user_id=current_user.id,
        device_id=device_in.device_id,
        device_name=device_in.device_name,
        platform=device_in.platform,
        app_version=device_in.app_version,
        os_version=device_in.os_version,
        is_trusted=True,
        is_revoked=False,
        last_seen_at=datetime.now(timezone.utc)
    )
    db.add(device)
    await db.commit()
    await db.refresh(device)
    return _device_to_response(device, device_in.device_id)

@router.get("/", response_model=DeviceListResponse)
async def list_devices(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
    include_revoked: bool = Query(default=False)
) -> Any:
    """
    List all devices for the current user.
    """
    from sqlalchemy.future import select
    stmt = select(Device).where(Device.user_id == current_user.id)
    if not include_revoked:
        stmt = stmt.where(Device.is_revoked == False)
    stmt = stmt.order_by(Device.last_seen_at.desc().nullslast())
    result = await db.execute(stmt)
    devices = result.scalars().all()
    
    # Get current device ID from request headers if available
    # For now, we'll mark the most recently used as current
    current_device_id = devices[0].device_id if devices else None
    
    return DeviceListResponse(
        devices=[_device_to_response(d, current_device_id) for d in devices]
    )

@router.get("/{device_id}", response_model=DeviceResponse)
async def get_device(
    device_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Get a specific device.
    """
    from sqlalchemy.future import select
    stmt = select(Device).where(
        Device.id == device_id,
        Device.user_id == current_user.id
    )
    result = await db.execute(stmt)
    device = result.scalar_one_or_none()
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    return _device_to_response(device)

@router.patch("/{device_id}", response_model=DeviceResponse)
async def update_device(
    device_id: str,
    device_in: DeviceUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Update device settings (name, trusted status).
    """
    from sqlalchemy.future import select
    stmt = select(Device).where(
        Device.id == device_id,
        Device.user_id == current_user.id
    )
    result = await db.execute(stmt)
    device = result.scalar_one_or_none()
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    
    if device_in.device_name is not None:
        device.device_name = device_in.device_name
    if device_in.is_trusted is not None:
        device.is_trusted = device_in.is_trusted
    
    await db.commit()
    await db.refresh(device)
    return _device_to_response(device)

@router.post("/{device_id}/revoke", response_model=RevokeResponse)
async def revoke_device(
    device_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Revoke a device (logs out all sessions on that device).
    """
    from sqlalchemy.future import select
    stmt = select(Device).where(
        Device.id == device_id,
        Device.user_id == current_user.id
    )
    result = await db.execute(stmt)
    device = result.scalar_one_or_none()
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    
    if device.is_revoked:
        return RevokeResponse(message="Device already revoked")
    
    device.is_revoked = True
    device.revoked_at = datetime.now(timezone.utc)
    device.is_trusted = False
    await db.commit()
    
    return RevokeResponse(message=f"Device '{device.device_name or device.device_id}' revoked successfully")

@router.post("/revoke-others", response_model=RevokeResponse)
async def revoke_other_devices(
    current_device_id: str = Query(..., description="Device ID to keep active"),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Revoke all other devices except the current one.
    """
    from sqlalchemy.future import select
    stmt = select(Device).where(
        Device.user_id == current_user.id,
        Device.device_id != current_device_id,
        Device.is_revoked == False
    )
    result = await db.execute(stmt)
    devices = result.scalars().all()
    
    count = 0
    for device in devices:
        device.is_revoked = True
        device.revoked_at = datetime.now(timezone.utc)
        device.is_trusted = False
        count += 1
    
    if count > 0:
        await db.commit()
    
    return RevokeResponse(message=f"Revoked {count} other device(s)")