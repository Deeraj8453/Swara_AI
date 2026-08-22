import os
import subprocess
import re

filter_script = '''import sys, re
msg = sys.stdin.read()
# Remove feat(core): Production Release Phase 52 -> Production Release
msg = re.sub(r'(?i)feat\(core\):\s*Production Release Phase 52', 'Production Release', msg)
msg = re.sub(r'(?i)feat\(core\):\s*Production Release Phase \d+', 'Production Release', msg)
# Remove Phase XX: or phase XX upgrade
msg = re.sub(r'(?i)^Phase\s*\d+\s*[-:]?\s*(upgrade)?\s*[-:]?\s*', '', msg, flags=re.MULTILINE)
msg = re.sub(r'(?i)feat:\s*phase\s*\d+\s*production upgrade\s*-\s*', '', msg, flags=re.MULTILINE)
# Remove chore:
msg = re.sub(r'(?i)^chore:\s*', '', msg, flags=re.MULTILINE)
print(msg.strip())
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
