"""trace.py <trace_processor> <trace>: prints every query of trace.sql (one per '-- #' heading)."""
import os
import subprocess
import sys

here = os.path.dirname(os.path.abspath(__file__))
sql = open(here + "/trace.sql").read()
head, *parts = sql.split("-- # ")
module, first = head.split("\n", 1)
for title, q in [("launch", first)] + [p.split("\n", 1) for p in parts]:
    with open("/tmp/q.sql", "w") as f:
        f.write(module + "\n" + q)
    r = subprocess.run([sys.argv[1], "-q", "/tmp/q.sql", sys.argv[2]], capture_output=True, text=True)
    print("==", title)
    print(r.stdout or r.stderr[-800:])
