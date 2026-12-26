import glob
import sys
import xml.etree.ElementTree as ET

n = f = s = 0
failed = []
for p in glob.glob(sys.argv[1] + "/*.xml"):
    r = ET.parse(p).getroot()
    n += int(r.get("tests", 0)); f += int(r.get("failures", 0)) + int(r.get("errors", 0)); s += int(r.get("skipped", 0))
    for c in r.iter("testcase"):
        for x in list(c.findall("failure")) + list(c.findall("error")):
            failed.append(" ".join(["FAILED", c.get("classname"), c.get("name"), (x.get("message") or "")[:400].replace("\n", " ")]))
print(f"{n} tests, {f} failed, {s} skipped")
print("\n".join(failed[:40]))
