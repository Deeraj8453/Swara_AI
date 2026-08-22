import os
import subprocess
import re

filter_script = '''import sys, re
msg = sys.stdin.read().strip()

# Map common keywords to the exact requested feature names
msg_lower = msg.lower()

if "sign" in msg_lower or "secur" in msg_lower:
    new_msg = "App Signing & Release Security"
elif "play store" in msg_lower or "release" in msg_lower:
    new_msg = "Play Store Release"
elif "backend" in msg_lower or "network" in msg_lower or "api" in msg_lower:
    new_msg = "Production Backend"
elif "database" in msg_lower or "room" in msg_lower or "sql" in msg_lower or "entity" in msg_lower:
    new_msg = "Production Database"
elif "rout" in msg_lower or "model" in msg_lower or "gemini" in msg_lower or "claude" in msg_lower:
    new_msg = "AI Model Routing"
elif "infra" in msg_lower or "koin" in msg_lower or "di" in msg_lower or "orchestrat" in msg_lower:
    new_msg = "Production AI Infrastructure"
else:
    new_msg = "Production Release"

print(new_msg)
'''

script_path = os.path.abspath('msg_filter.py').replace('\\', '/')

with open(script_path, 'w') as f:
    f.write(filter_script)

env = os.environ.copy()
env['FILTER_BRANCH_SQUELCH_WARNING'] = '1'

# Run git filter-branch
subprocess.run(['git', 'filter-branch', '-f', '--msg-filter', f'python "{script_path}"', '--', '--all'], env=env)

# Cleanup
if os.path.exists(script_path):
    os.remove(script_path)
