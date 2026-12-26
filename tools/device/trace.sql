INCLUDE PERFETTO MODULE android.startup.startups;
SELECT package, startup_type, dur/1e6 AS ms FROM android_startups;
-- # main thread, states until the first frame
SELECT ts.state, ts.io_wait, round(sum(min(ts.ts+ts.dur, s.ts_end)-max(ts.ts, s.ts))/1e6,1) AS ms
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid AND t.is_main_thread=1
JOIN thread_state ts ON ts.utid=t.utid WHERE ts.ts<s.ts_end AND ts.ts+ts.dur>s.ts GROUP BY 1,2 ORDER BY 3 DESC;
-- # main thread slices over 4 ms (start from launch, length, depth)
SELECT round((sl.ts-s.ts)/1e6,1) AS at_ms, round(sl.dur/1e6,1) AS ms, sl.depth, substr(sl.name,1,110) AS name
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid AND t.is_main_thread=1
JOIN thread_track tt ON tt.utid=t.utid JOIN slice sl ON sl.track_id=tt.id
WHERE sl.ts<s.ts_end+800e6 AND sl.dur>4e6 ORDER BY sl.ts LIMIT 160;
-- # slices by name on the main thread until the first frame
SELECT count(*) AS n, round(sum(sl.dur)/1e6,1) AS ms, substr(CASE WHEN sl.name GLOB 'VerifyClass*' THEN 'VerifyClass' WHEN sl.name GLOB 'JIT compiling*' THEN 'JIT compiling' WHEN sl.name GLOB 'L*;' THEN 'class load' WHEN sl.name GLOB 'binder*' THEN 'binder' ELSE sl.name END,1,70) AS name
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid AND t.is_main_thread=1
JOIN thread_track tt ON tt.utid=t.utid JOIN slice sl ON sl.track_id=tt.id
WHERE sl.ts<s.ts_end GROUP BY 3 ORDER BY 2 DESC LIMIT 45;
-- # busiest threads of the app until the first frame
SELECT t.name, round(sum(ts.dur)/1e6,1) AS running_ms
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid
JOIN thread_state ts ON ts.utid=t.utid WHERE ts.state='Running' AND ts.ts>s.ts AND ts.ts<s.ts_end GROUP BY t.utid ORDER BY 2 DESC LIMIT 25;
-- # slices by name on other threads until the first frame
SELECT t.name AS thread, count(*) AS n, round(sum(sl.dur)/1e6,1) AS ms, substr(CASE WHEN sl.name GLOB 'VerifyClass*' THEN 'VerifyClass' WHEN sl.name GLOB 'JIT compiling*' THEN 'JIT compiling' WHEN sl.name GLOB 'L*;' THEN 'class load' ELSE sl.name END,1,70) AS name
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid AND t.is_main_thread=0
JOIN thread_track tt ON tt.utid=t.utid JOIN slice sl ON sl.track_id=tt.id
WHERE sl.ts<s.ts_end AND sl.depth=0 GROUP BY 1,4 ORDER BY 3 DESC LIMIT 30;
-- # what the graphics thread did until the first frame
SELECT count(*) AS n, round(sum(sl.dur)/1e6,1) AS ms, sl.depth, substr(sl.name,1,90) AS name
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN thread t ON t.upid=p.upid AND t.name='RenderThread'
JOIN thread_track tt ON tt.utid=t.utid JOIN slice sl ON sl.track_id=tt.id
WHERE sl.ts<s.ts_end AND sl.ts>=s.ts GROUP BY 3,4 ORDER BY 2 DESC LIMIT 70;
-- # the opening parts, from launch
SELECT round((sl.ts-s.ts)/1e6,1) AS at_ms, round(sl.dur/1e6,1) AS ms, sl.name
FROM android_startups s JOIN android_startup_processes p USING (startup_id) JOIN process_track pt ON pt.upid=p.upid JOIN slice sl ON sl.track_id=pt.id
WHERE sl.name GLOB 'Opening*' ORDER BY sl.ts;
