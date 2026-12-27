INCLUDE PERFETTO MODULE android.startup.startups;
WITH s AS (SELECT startup_id, ts, ts_end, dur FROM android_startups WHERE package = 'com.aakash.novafork' ORDER BY ts LIMIT 1),
-- Not by android_startup_processes: it is empty for some traces.
p AS (SELECT t.upid FROM slice sl JOIN thread_track tt ON sl.track_id = tt.id JOIN thread t USING (utid) WHERE sl.name GLOB 'performCreate:com.aakash.novafork*' ORDER BY sl.ts LIMIT 1),
main AS (SELECT utid FROM thread JOIN p USING (upid) WHERE is_main_thread = 1),
ms AS (SELECT sl.ts, sl.dur, sl.name, sl.depth FROM slice sl JOIN thread_track tt ON sl.track_id = tt.id JOIN main USING (utid)),
rt AS (SELECT sl.ts, sl.dur, sl.name FROM slice sl JOIN thread_track tt ON sl.track_id = tt.id JOIN thread t USING (utid) JOIN p USING (upid) WHERE t.name = 'RenderThread'),
ps AS (SELECT sl.ts, sl.dur, sl.name FROM slice sl JOIN process_track pt ON sl.track_id = pt.id JOIN p USING (upid)),
d AS (SELECT min(ts) AS ts FROM ms WHERE name GLOB 'draw-VRI*'),
st AS (SELECT ts.state, min(ts.ts + ts.dur, d.ts) - max(ts.ts, s.ts) AS dur FROM thread_state ts JOIN main USING (utid), s, d WHERE ts.ts < d.ts AND ts.ts + ts.dur > s.ts)
SELECT
  round((SELECT dur FROM s) / 1e6) AS frame,
  round((SELECT d.ts - s.ts FROM d, s) / 1e6) AS handed,
  round((SELECT sum(dur) FROM st WHERE state <> 'S') / 1e6) AS busy,
  round((SELECT sum(dur) FROM st WHERE state = 'S') / 1e6) AS waiting,
  round((SELECT sum(dur) FROM st WHERE state = 'Running') / 1e6) AS running,
  round((SELECT min(ms.ts) - s.ts FROM ms, s WHERE name = 'bindApplication') / 1e6) AS bind_from,
  round((SELECT max(ms.ts + ms.dur) - s.ts FROM ms, s WHERE name = 'bindApplication') / 1e6) AS bind_to,
  round((SELECT min(ms.ts + ms.dur) - s.ts FROM ms, s WHERE name = 'activityResume') / 1e6) AS resumed,
  -- From the screen being ready for a frame to that frame being handed over: making Home.
  round((SELECT d.ts - max(ms.ts + ms.dur) FROM ms, d WHERE name = 'activityResume' AND ms.ts < d.ts) / 1e6) AS making,
  round((SELECT min(ms.ts) - s.ts FROM ms, s, d WHERE name GLOB 'Choreographer#doFrame*' AND ms.ts < d.ts) / 1e6) AS first_layout,
  round((SELECT max(rt.ts + rt.dur) - s.ts FROM rt, s WHERE name GLOB '*reloadGlContext*') / 1e6) AS gpu_ready,
  round((SELECT dur FROM rt WHERE name GLOB 'DrawFrame*' ORDER BY ts LIMIT 1) / 1e6) AS gpu_first,
  round((SELECT max(ps.ts + ps.dur) - s.ts FROM ps, s WHERE name = 'Opening: picture') / 1e6) AS picture,
  -- The last new kind of thing drawn: Home with everything on it, picture included.
  round((SELECT max(r.ts + r.dur) - s.ts FROM rt r, s WHERE r.name GLOB 'DrawFrame*' AND r.ts < s.ts + 3e9
    AND EXISTS (SELECT 1 FROM rt c WHERE c.name = 'shader_compile' AND c.ts >= r.ts AND c.ts < r.ts + r.dur)) / 1e6) AS whole,
  (SELECT count(*) FROM rt c, (SELECT ts, dur FROM rt WHERE name GLOB 'DrawFrame*' ORDER BY ts LIMIT 1) f
    WHERE c.name = 'shader_compile' AND c.ts >= f.ts AND c.ts < f.ts + f.dur) AS shaders_first,
  (SELECT count(*) FROM rt c, s WHERE c.name = 'shader_compile' AND c.ts < s.ts + 3e9) AS shaders,
  round((SELECT sum(c.dur) FROM rt c, s WHERE c.name = 'shader_compile' AND c.ts < s.ts + 3e9) / 1e6) AS shader_ms;
