"""starts.py <trace_processor> <traces...>: the parts of every traced start, and their medians by build and state.

A trace is called st_<build>_<state>_<n>.pftrace. In ms from the tap:
frame       Android's first drawn frame
handed      the app has made its first frame and hands it to the graphics thread
busy        the main thread at work (or kept from it by the storage or a full processor) until then
waiting     the main thread asleep until then, waiting for something else
gpu_ready, gpu_first: the emulator setting up its software graphics, and drawing the first frame in it
whole       the last new kind of thing is drawn: Home with its picture and everything else on it
shaders...  how many small graphics programs were made, in the first frame and in all; a phone keeps them
            after the first start, this emulator makes them again every time (about 50 ms each)
"""
import collections
import csv
import json
import os
import statistics
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

here = os.path.dirname(os.path.abspath(__file__))


def read(path):
    r = subprocess.run([sys.argv[1], "-q", here + "/starts.sql", path], capture_output=True, text=True)
    rows = list(csv.DictReader(r.stdout.strip().splitlines()))
    if not rows:
        return path, r.stderr[-300:]
    return path, {k: (float(v) if v not in ("", "[NULL]", "NULL") else None) for k, v in rows[0].items()}


groups = collections.OrderedDict()
with ThreadPoolExecutor(4) as pool:
    for path, row in pool.map(read, sorted(sys.argv[2:])):
        name = os.path.basename(path)[3:-8]
        if isinstance(row, str):
            print("UNREAD", name, row)
            continue
        print("RUN", name, json.dumps(row))
        groups.setdefault(name.rsplit("_", 1)[0], []).append(row)
for name, rows in groups.items():
    mid = {}
    for k in rows[0]:
        v = [r[k] for r in rows if r[k] is not None]
        mid[k] = round(statistics.median(v)) if v else None
    print("MEDIAN", name, "n=%d" % len(rows), json.dumps(mid))
