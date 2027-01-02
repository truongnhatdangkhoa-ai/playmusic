"""Mở thử app trên máy ảo trước khi phát hành.
Lỗi nặng (app tự đóng, không mở được, chế độ an toàn hỏng) => dừng phát hành.
Các chức năng khác được thử và ghi kết quả vào shots/report.txt."""
import os, re, subprocess, sys, time, traceback
import uiautomator2 as u2
PKG = "com.playmusic.app"
FULL = bool(os.environ.get("SHOTS_IN_LOG"))
# PHAN = nhac | truyen | phong-cach: ba máy ảo chạy song song, mỗi máy một phần; bỏ trống là chạy hết
PHAN = os.environ.get("PHAN", "")
os.makedirs("shots", exist_ok=True)
rep = []; hard = []

def sh(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace")
    if check and r.returncode: raise RuntimeError(r.stdout + r.stderr)
    return r.stdout + r.stderr
def shell(c): return sh("shell", c)
def log(s): print(s, flush=True); rep.append(s)
def pid(): return shell(f"pidof {PKG}").strip()
def fatal():
    out = sh("logcat", "-d", "-b", "crash")
    # chỉ tính lỗi của chính tiến trình app (yt-dlp là chương trình ARM, không chạy được trên máy ảo x86)
    return out if re.search(r"FATAL EXCEPTION[\s\S]{0,200}Process: " + re.escape(PKG), out) or f">>> {PKG} <<<" in out else ""
n = [0]
def shot(name):
    n[0] += 1
    try: d.screenshot(f"shots/{n[0]:02d}_{name}.png")
    except Exception as e: log(f"  (không chụp được {name}: {e})")
def has(t, timeout=5): return d(textContains=t).wait(timeout=timeout) or d(descriptionContains=t).exists
def tap(t, timeout=6, exact=False):
    for sel in ([d(text=t), d(description=t)] if exact else [d(text=t), d(description=t), d(textContains=t), d(descriptionContains=t)]):
        if sel.wait(timeout=timeout if sel is not None else 1): sel[0].click(); time.sleep(0.7); return
        timeout = 1
    raise AssertionError(f"không thấy '{t}'")
def step(name, fn, critical=False, phan="nhac"):
    if PHAN and phan and phan != PHAN: return
    try:
        r = fn(); log(f"OK    {name}" + (f": {r}" if r else ""))
    except Exception as e:
        log(f"FAIL  {name}: {type(e).__name__} {str(e)[:300]}"); shot("fail_" + re.sub(r"\W+", "_", name)[:30])
        if critical: hard.append(name)
    c = fatal()
    if c:
        log("CRASH trong bước: " + name + "\n" + c[:3000] + "\n…\n" + c[-3000:]); hard.append("crash: " + name)
        sh("logcat", "-b", "crash", "-c"); start()
def find(t, tries=40):
    """cuộn xuống tới khi thấy chữ"""
    for _ in range(tries):
        if t in d.dump_hierarchy(): d.swipe(540, 1300, 540, 1000, 0.6); time.sleep(0.8); return
        d.swipe(540, 1400, 540, 1000, 0.6); time.sleep(0.4)
    raise AssertionError(f"cuộn không thấy '{t}'")
def start():
    shell(f"am start -W -n {PKG}/.MainActivity"); time.sleep(6)
def home():
    for _ in range(7):
        if d(text="Kỳ Kỳ").wait(timeout=4):
            # máy ảo chậm có lúc trả về màn hình cũ: chờ rồi xem lại cho chắc đang ở Trang chủ
            time.sleep(1.5)
            if d(text="Kỳ Kỳ").exists and d(description="Cài đặt").exists: return
        d.press("back")
    raise AssertionError("không về được Trang chủ")
def tab(t):
    """từ bất cứ đâu về Trang chủ rồi mở một phần"""
    home()
    if t == "Trang chủ": return
    if t == "Thư viện": tap("Nghe nhạc", exact=True); tap("Bài hát", exact=True); return
    tap(t, exact=True)
def media():
    """trạng thái phiên phát nhạc"""
    o = shell("dumpsys media_session")
    i = o.find(PKG); m = re.search(r"state=PlaybackState \{state=(\w+)\(?(\d*)\)?, position=(-?\d+).*?speed=([\d.]+)", o[i:])
    return (m.group(1), int(m.group(3)), float(m.group(4))) if m else (None, 0, 0)

sh("root"); time.sleep(3); sh("wait-for-device")
shell("settings put global hide_error_dialogs 1"); time.sleep(25)  # chờ máy ảo ổn định, ẩn hộp báo treo của launcher
for i in (1, 2, 3): sh("push", f"ci/media/song{i}.m4a", f"/sdcard/Music/song{i}.m4a")
shell("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(4)
print(sh("install", "-r", "-g", "PlayMusic.apk"))
sh("logcat", "-b", "crash", "-c")
d = u2.connect(); d.implicitly_wait(5)

def t_launch():
    start(); assert pid(), "tiến trình không còn"; assert has("Nghe nhạc", 20), "không thấy giao diện"
    shot("home"); time.sleep(12); assert pid(), "app tự đóng sau khi mở"
step("Mở app", t_launch, True, phan="")
def t_tabs():
    for t in ("Nghe nhạc", "Thư viện", "Truyện", "Karaoke", "YouTube", "Cài đặt", "Trang chủ"):
        tab(t); time.sleep(1.5); shot("tab_" + str(n[0])); assert pid(), t
step("Mở các phần", t_tabs, True, phan="")
def t_play():
    tab("Thư viện"); tap("Bai Thu Mot"); time.sleep(4); a = media(); time.sleep(2); b = media()
    assert b[0] == "PLAYING", (a, b); shot("playing"); return f"{a} -> {b}"
step("Phát nhạc trên máy", t_play, True)
def title():
    o = shell("dumpsys media_session"); m = re.search(r"description=([^,\n]+)", o[o.find(PKG):]); return m.group(1).strip() if m else None
def t_through():
    """chạm chỗ trống trên màn hình Đang phát không được rơi xuống danh sách bài bên dưới"""
    b = d(textContains="Bai Thu Ba")[0].info["bounds"]; before = title()
    d(textContains="Bai Thu Mot")[-1].click(); time.sleep(1.5); assert has("ĐANG PHÁT TỪ"), "chưa mở màn hình Đang phát"
    d.click((b["left"] + b["right"]) // 2, (b["top"] + b["bottom"]) // 2); time.sleep(3); after = title(); shot("tap_through")
    d.press("back"); time.sleep(1); assert before and before == after, f"chạm xuyên: {before} -> {after}"; return after
step("Chạm chỗ trống không xuyên xuống dưới", t_through)
def t_speed():
    d(textContains="Bai Thu Mot")[-1].click() if d(textContains="Bai Thu Mot").count > 1 else tap("Bai Thu Mot")
    time.sleep(1.5); shot("now_playing"); tap("Thêm", exact=True); tap("Tốc độ phát"); tap("1.5x", exact=True); time.sleep(1); shot("speed")
    s = media(); tap("1x", exact=True); d.press("back"); time.sleep(1); assert abs(s[2] - 1.5) < .01, s; return s
step("Tốc độ phát 1.5x", t_speed)
def t_set():
    tab("Cài đặt")
    find("Cân bằng âm lượng"); tap("Cân bằng âm lượng")
    find("4 giây"); shot("settings_quality"); tap("4 giây", exact=True)
    find("Nhớ tạm nhạc"); time.sleep(1); shot("settings_cache")
    find("Nhật ký lỗi"); shot("settings_crash"); time.sleep(3); assert pid()
step("Cài đặt mới (cân bằng, chuyển mượt, bộ nhớ tạm)", t_set)

def t_backtab():
    """đang mở danh sách con trong Thư viện, bấm Back lần lượt: về Thư viện, Nghe nhạc, Trang chủ, không thoát app"""
    tab("Thư viện"); tap("Playlist", exact=True); tap("Nghe gần đây", exact=True); time.sleep(1)
    d.press("back"); time.sleep(1); assert d(text="Thư viện").exists, "Back từ danh sách con phải về Thư viện"
    d.press("back"); time.sleep(1); assert d(text="Âm nhạc của bạn").wait(timeout=6), "Back từ Thư viện phải về Nghe nhạc"
    d.press("back"); time.sleep(1.5); shot("back_tab")
    ok = d(text="Kỳ Kỳ").exists
    if not ok: start()
    assert ok, "Back làm thoát app"
step("Nút Back lùi từng màn hình", t_backtab)

# đặt sẵn một beat để thử hát và thu âm (máy ảo không chạy được mô hình tách giọng đủ nhanh)
def t_kara():
    rows = shell("content query --uri content://media/external/audio/media --projection _id:title")
    sid = re.search(r"_id=(\d+), title=Bai Thu Mot", rows).group(1)
    base = f"/data/data/{PKG}/files/karaoke"; own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    shell(f"mkdir -p {base}"); sh("push", "ci/media/song1.m4a", f"{base}/local_{sid}.m4a")
    shell(f"""echo '{{"id":"local:{sid}","title":"Bai Thu Mot","artist":"CI","yt":""}}' > {base}/local_{sid}.json""")
    shell(f"chown -R {own} {base}; restorecon -R {base}")
    shell(f"am force-stop {PKG}"); start(); tab("Karaoke"); tap("Beat (1)"); shot("beats"); tap("Hát", exact=True); time.sleep(3); shot("karaoke")
    assert has("Beat AI"), "không có nút Beat AI"; tap("Bài trước", exact=True)
    tap("Tăng tông", exact=True); tap("Tăng tông", exact=True); tap("Lời sớm hơn", exact=True); time.sleep(1); shot("karaoke_tone")
    t = d.dump_hierarchy(); assert "+2" in t, "tông không đổi"; assert "0.25s" in t or "0,25s" in t, "lời không đổi"
    s = media(); assert s[0] == "PLAYING", s; return s
step("Karaoke: beat, đổi tông, chỉnh lời", t_kara)
def t_lyrics():
    """chữ chạy phải đúng mẫu B: ruột trắng viền hồng, đã hát ruột vàng viền hồng đậm"""
    import json
    rows = shell("content query --uri content://media/external/audio/media --projection _id:title")
    sid = re.search(r"_id=(\d+), title=Bai Thu Mot", rows).group(1); lrc = []
    for i in range(24):
        words = ("Chiều nay gió nhẹ, qua hiên nhà vắng" if i % 2 == 0 else "Em về ngang phố").split(); b = i * 8
        tm = lambda x: f"{int(x // 60):02d}:{x % 60:05.2f}"
        lrc.append(f"[{tm(b)}]" + " ".join(f"<{tm(b + j * 7 / len(words))}>{w}" for j, w in enumerate(words)) + f"<{tm(b + 7.5)}>")
    open("lrc.json", "w").write(json.dumps({"syncedLyrics": "\n".join(lrc)}, ensure_ascii=False))
    base = f"/data/data/{PKG}/files/lyrics"; own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    shell(f"mkdir -p {base}"); sh("push", "lrc.json", f"{base}/m_local_{sid}.json"); shell(f"chown -R {own} {base}; restorecon -R {base}")
    shell(f"am force-stop {PKG}"); start(); tab("Karaoke"); tap("Beat (1)"); tap("Hát", exact=True); time.sleep(3)
    tap("Lùi 10 giây"); time.sleep(3); best = (0, 0, 0)
    for k in range(6):
        im = d.screenshot().convert("RGB"); im.save(f"shots/lyrics_{k}.png"); w, h = im.size; im = im.crop((0, h // 3, w, h * 3 // 4)); px = list(im.getdata())
        near = lambda c: sum(1 for p in px if all(abs(p[i] - c[i]) < 14 for i in range(3)))
        r = (near((255, 212, 0)), near((194, 24, 91)), near((122, 15, 58))); best = max(best, r, key=min); time.sleep(1.2)
    assert min(best) > 1500, f"màu chữ sai (vàng, hồng, hồng đậm) = {best}"; return f"vàng {best[0]}, hồng {best[1]}, hồng đậm {best[2]} điểm ảnh"
step("Chữ chạy karaoke đúng mẫu", t_lyrics)
def t_rec():
    tap("Thu âm", exact=True); shot("record_dialog"); tap("Thu từ đầu bài"); time.sleep(7); assert has("Đang thu"); shot("recording")
    tap("Dừng thu"); assert has("Bản thu của bạn", 8); shot("take"); tap("Nghe thử"); time.sleep(5); shot("preview"); tap("Lưu", exact=True)
    assert has("Đã lưu vào", 40), "chưa lưu xong"; shot("take_saved"); tap("Xong", exact=True)
    r = shell("ls -la /sdcard/Music/PlayMusic/"); assert "Tôi hát" in r, r; return r.strip().splitlines()[-1]
step("Thu âm, ghép beat, lưu", t_rec)
def t_export():
    d.press("back"); time.sleep(1); tap("Tùy chọn beat"); shot("beat_menu"); tap("Lưu vào thư mục Nhạc"); time.sleep(4)
    r = shell("ls /sdcard/Music/PlayMusic/"); assert "(Beat)" in r, r; return r.replace("\n", " | ")
step("Lưu beat ra thư mục Nhạc", t_export)
def t_auto():
    q = shell("dumpsys package " + PKG); assert "MediaBrowserService" in q; return "dịch vụ duyệt nhạc đã khai báo"
step("Android Auto: khai báo", t_auto)
def t_beat():
    """tách beat thật trong lúc app ở ngoài màn hình"""
    tab("Karaoke"); tap("Trên máy", exact=True); time.sleep(1); shot("kara_local")
    assert d(textContains="Bai Thu Ba").wait(timeout=15); y = d(textContains="Bai Thu Ba")[0].info["bounds"]; my = (y["top"] + y["bottom"]) // 2
    btn = min((b for b in d(description="Tùy chọn")), key=lambda b: abs((b.info["bounds"]["top"] + b.info["bounds"]["bottom"]) // 2 - my))
    btn.click(); time.sleep(1); tap("Tạo beat AI"); time.sleep(2); d.press("home"); time.sleep(3)
    assert "WorkService" in shell(f"dumpsys activity services {PKG}"), "dịch vụ nền không chạy"
    d.open_notification(); time.sleep(2); shot("beat_notification"); d.press("back"); shell(f"am kill {PKG}")
    t0 = time.time()
    while time.time() - t0 < 420:
        if len([l for l in shell(f"ls /data/data/{PKG}/files/karaoke").split() if l.endswith(".m4a") and ".tmp." not in l]) >= 2: break
        time.sleep(5)
    else: raise AssertionError("chưa xong sau 7 phút: " + shell(f"ls -la /data/data/{PKG}/files/karaoke /data/data/{PKG}/files/karaoke-model"))
    took = int(time.time() - t0); time.sleep(3); assert "WorkService" not in shell(f"dumpsys activity services {PKG}"), "dịch vụ nền không tự tắt"
    d.open_notification(); time.sleep(2); shot("beat_done"); d.press("back"); start(); return f"{took} giây"
if FULL: step("Tách beat khi app chạy nền", t_beat)
def t_inst():
    import glob
    c = f"/data/data/{PKG}/cache"; own = shell(f"stat -c %u:%g {c}").strip(); sh("push", "ci/media/clip.mp4", f"{c}/clip.mp4"); shell(f"chown {own} {c}/clip.mp4; restorecon {c}/clip.mp4")
    f = glob.glob("testapk/**/*.apk", recursive=True)[0]; r = sh("install", "-r", "-g", "-t", f); assert "Success" in r, r
    shell(f"am force-stop {PKG}"); p = subprocess.Popen(["adb", "shell", f"am instrument -w {PKG}.test/androidx.test.runner.AndroidJUnitRunner"], stdout=subprocess.PIPE, text=True, errors="replace")
    t0 = time.time(); pressed = False
    while p.poll() is None and time.time() - t0 < 420:
        if not pressed and "PIP_READY" in shell("logcat -d -s InstTest"): shell("input keyevent 3"); pressed = True; time.sleep(3); shot("pip")
        time.sleep(1)
    o = p.stdout.read(); print(o)
    shell("logcat -d -s InstTest").splitlines() and log("   " + "\n   ".join(l.split("InstTest:")[-1].strip() for l in shell("logcat -d -s InstTest").splitlines() if "InstTest:" in l))
    assert "OK (" in o, o[-1500:]; return re.search(r"OK \(.*\)", o).group(0)
step("Nhớ tạm, Android Auto, chuyển mượt, video thu nhỏ", t_inst)
start()
def t_bg():
    d.press("home"); time.sleep(3); assert pid(); shell(f"am start -n {PKG}/.MainActivity"); time.sleep(3); assert pid(); shot("back_again")
step("Ra ngoài rồi mở lại", t_bg, True)
# ---- phần Truyện ----
def story():
    """trạng thái phiên đọc truyện: (trạng thái, câu)"""
    o = shell("dumpsys media_session"); m = re.search(r"truyen com\.playmusic\.app/truyen[\s\S]*?state=PlaybackState \{state=(\w+)\(?\d*\)?, position=(\d+)", o)
    return (m.group(1), int(m.group(2)) // 1000) if m else (None, 0)
def until(sec, f, what):
    t0 = time.time()
    while time.time() - t0 < sec:
        if f(): return int(time.time() - t0)
        time.sleep(1)
    raise AssertionError(what)
def t_shelf():
    tab("Truyện"); assert has("Tủ truyện", 25), "trang truyện không mở"; assert has("Ngọn đèn bên bến sông", 5); shot("tu_truyen")
    d(textStartsWith="Ngọn đèn bên bến sông")[0].click(); assert has("Nhạc nền", 10), "không mở được trang đọc"; time.sleep(1); shot("trang_doc")
    tap("Nhạc nền"); assert has("Nhạc nền khi nghe truyện"); tap("Mới thêm", exact=True); time.sleep(1); shot("nhac_nen"); d.press("back"); time.sleep(1)
step("Tủ truyện, trang đọc, chọn nhạc nền", t_shelf, phan="truyen")
def t_piper():
    """tải giọng Piper thật rồi đọc bằng giọng đó"""
    if not d(description="Tuỳ chỉnh").exists: tab("Truyện"); d(textStartsWith="Con mèo giữ thư viện")[0].click(); time.sleep(1.5)
    tap("Tuỳ chỉnh"); time.sleep(1)
    for _ in range(12):
        if d(text="Giọng Piper").exists: break
        d.swipe(540, 1900, 540, 1400, 0.4); time.sleep(0.5)
    tap("Giọng Piper", exact=True); time.sleep(1); d.swipe(540, 1900, 540, 1100, 0.5); time.sleep(1.5); tap("Tải về máy", exact=True); shot("tai_giong")
    dl = until(240, lambda: d(textContains="Đang dùng giọng").exists, "tải giọng không xong"); shot("giong"); d.press("back"); time.sleep(1)
    n = d(description="Nghe"); log(f"  nút Nghe: {n.count}, chữ Nghe: {d(text='Nghe').count}"); tap("Nghe", exact=True); time.sleep(4); shot("bam_nghe"); log("  " + str(story())); op = until(90, lambda: story()[0] == "PLAYING", "không đọc")
    a = story()[1]; n = until(240, lambda: story()[1] > a, "không sang câu sau"); shot("dang_doc"); return f"tải {dl}s, mở {op}s, sang câu sau {n}s"
if FULL: step("Giọng Piper: tải và đọc", t_piper, phan="truyen")
if FULL and PHAN != "nhac": log("  nhật ký truyện:\n" + sh("logcat", "-d", "-s", "KyKy:V")[-5000:])
def t_story_bg():
    """về Trang chủ, tắt màn hình: vẫn đọc tiếp; bấm nhạc thì truyện dừng và ngược lại"""
    home(); shot("home_truyen")
    if story()[0] != "PLAYING": tap("Nghe truyện"); until(60, lambda: story()[0] == "PLAYING", f"không đọc: {story()}")
    a = story()[1]; shell("input keyevent 223"); t = until(90, lambda: story()[1] != a, "tắt màn hình thì ngừng đọc"); time.sleep(3); b = story(); shell("input keyevent 224; wm dismiss-keyguard"); time.sleep(2)
    assert b[0] == "PLAYING", b
    act = shell("dumpsys audio | grep -c 'state:started'").strip()
    tap("Phát nhạc"); until(15, lambda: d(description="Tạm dừng nhạc").exists, "nhạc không phát"); time.sleep(2); shot("home_nhac"); s1 = story(); assert s1[0] != "PLAYING", f"truyện vẫn đọc: {s1}"
    tap("Nghe truyện"); until(60, lambda: story()[0] == "PLAYING", f"truyện không đọc lại: {story()}"); until(8, lambda: not d(description="Tạm dừng nhạc").exists, "nhạc vẫn phát khi đọc truyện")
    tap("Karaoke", exact=True); time.sleep(1); shot("thanh_phat_truyen"); home(); tap("Tạm dừng truyện"); until(10, lambda: story()[0] != "PLAYING", "không dừng"); return f"đọc tiếp khi tắt màn hình ({t}s sang câu), {act} nguồn âm thanh"
step("Truyện đọc nền, nhường nhau với nhạc", t_story_bg, phan="truyen")
def t_timer():
    tab("Cài đặt"); find("Đặt hẹn giờ"); time.sleep(1); b = d(text="Đặt hẹn giờ")
    for k in range(3):
        log(f"  nút hẹn giờ: {b.count} nút, {b.info['bounds']}"); b.click(); time.sleep(2); shot(f"bang_hen_gio_{k}")
        if has("Theo thời gian", 1): break
    log("  chữ trên màn hình: " + " | ".join(re.findall(r'text="([^"]+)"', d.dump_hierarchy()))[:700])
    tap("Hết chương này", exact=True); time.sleep(1); tap("Đặt hẹn giờ"); assert has("Dừng khi hết chương"); shot("hen_gio"); tap("Tắt hẹn giờ"); home()
step("Hẹn giờ hết chương", t_timer, phan="truyen")
def reopen_story():
    shell(f"am start -W -n {PKG}/.MainActivity"); home(); tap("Nghe truyện"); op = until(120, lambda: story()[0] == "PLAYING", "không đọc")
    a = story()[1]; return f"mở {op}s, sang câu {until(300, lambda: story()[0] == 'PLAYING' and story()[1] != a, 'không sang câu sau')}s"
def t_piper_again():
    """tắt hẳn app rồi mở lại: đọc tiếp bằng bản giọng đã lưu"""
    shell(f"am force-stop {PKG}"); sh("logcat", "-c"); r = reopen_story(); o = sh("logcat", "-d", "-s", "KyKy:V"); assert "tạo tiếng" in o and "hỏng" not in o, o[-1500:]; return r
def t_piper_copy():
    """bấm Nghe ngay lúc giọng đang được chép vào máy"""
    shell(f"am force-stop {PKG}"); shell(f"rm -rf /data/data/{PKG}/files/piper/*"); sh("logcat", "-c"); r = reopen_story(); o = sh("logcat", "-d", "-s", "KyKy:V"); assert "tạo tiếng" in o and "hỏng" not in o and "chép thiếu" not in o, o[-1500:]; return r
def t_piper_backup():
    """bộ đọc của máy không chạy được: tự đọc bằng bộ dự phòng trong trang"""
    v = f"/data/data/{PKG}/files/piper"; shell(f"am force-stop {PKG}"); shell(f"rm -rf {v}/*; mkdir -p {v}/ngochuyennew.onnx; touch {v}/ngochuyennew.onnx/x"); sh("logcat", "-c")
    try: r = reopen_story()
    finally: o = sh("logcat", "-d", "-s", "KyKy:V"); log("  " + o[-1500:])
    assert "bộ đọc của máy không chạy" in o, "chưa thử được bộ dự phòng"; shot("du_phong"); return r
if FULL: step("Giọng Piper sau khi mở lại app", t_piper_again, phan="truyen"); step("Giọng Piper: bấm Nghe khi đang chép giọng", t_piper_copy, phan="truyen"); step("Giọng Piper bằng bộ dự phòng", t_piper_backup, phan="truyen")
def t_find():
    home(); tap("Tìm kiếm", exact=True); d.send_keys("meo giu"); time.sleep(1.5); assert has("Con mèo giữ thư viện"), "tìm không ra truyện"; shot("tim"); home()
step("Tìm kiếm ra truyện", t_find, phan="truyen")
STYLES = re.findall(r'AppStyle\("(\w+)", "([^"]+)"', open("app/src/main/java/com/playmusic/app/ui/theme/Scenes.kt", encoding="utf8").read())
def set_style(k):
    """ghi thẳng phong cách vào cài đặt của app rồi mở lại"""
    f = f"/data/data/{PKG}/shared_prefs/playmusic.xml"; shell(f"am force-stop {PKG}"); x = shell(f"cat {f}"); assert "</map>" in x, x[:200]
    x = re.sub(r'\s*<string name="style">[^<]*</string>', "", x).replace("</map>", f'<string name="style">{k}</string></map>')
    open("prefs.xml", "w", encoding="utf8").write(x); own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    sh("push", "prefs.xml", f); shell(f"chown {own} {f}; chmod 660 {f}; restorecon {f}"); start()
def t_style_pick():
    """chọn phong cách trong Cài đặt: đổi ngay, mở lại app vẫn giữ"""
    assert len(STYLES) == 10, STYLES; tab("Cài đặt"); find("Mây hồng dễ thương"); shot("chon_phong_cach"); tap("Mây hồng dễ thương", exact=True); time.sleep(1.5); shot("chon_may")
    f = f"/data/data/{PKG}/shared_prefs/playmusic.xml"; assert '"style">may<' in shell(f"cat {f}"), "chưa lưu"; home()
step("Chọn phong cách trong Cài đặt", t_style_pick, phan="phong-cach")
def t_styles():
    for i, (k, name) in enumerate(STYLES):
        set_style(k); home(); time.sleep(1)
        bar = "LIGHT_STATUS_BARS" in "".join(l for l in shell("dumpsys window windows").split("Window #") if f"{PKG}/" in l.splitlines()[0]); log(f"  {k}: chữ thanh trạng thái {'tối' if bar else 'sáng'}")
        shot("pc_" + k + "_nha"); tab("Truyện"); assert has("Con mèo giữ thư viện", 25), k
        if i < 2: shot("pc_" + k + "_tu")
        d(textStartsWith="Con mèo giữ thư viện")[-1].click(); assert has("Tuỳ chỉnh", 10), k; time.sleep(1.5); shot("pc_" + k + "_doc"); assert pid(), k
        tab("Nghe nhạc"); time.sleep(1); shot("pc_" + k + "_nhac")
        if i in (1, 3, 7): tab("Thư viện"); tap("Bai Thu Mot"); time.sleep(2); home(); shot("pc_" + k + "_nha2"); d(textContains="Bai Thu Mot")[0].click(); time.sleep(2); shot("pc_" + k + "_phat")
    set_style("tim"); home(); return f"{len(STYLES)} phong cách"
if FULL: step("Mười phong cách có hình nền", t_styles, phan="phong-cach")
def t_safe():
    shell(f"am force-stop {PKG}"); f = f"/data/data/{PKG}/shared_prefs/crashguard.xml"
    ver = re.search(r"versionCode=(\d+)", shell("dumpsys package " + PKG)).group(1); own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    shell(f"""echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="early" value="2" /><int name="ver" value="{ver}" /></map>' > {f}; chown {own} {f}; restorecon {f}""")
    # Android có thể tự gọi lại dịch vụ nhạc ngay sau force-stop (khung nhạc của hệ thống): tiến trình đó đã nhớ số liệu cũ,
    # nên phải đóng thêm lần nữa sau khi ghi tệp, liền trước lúc mở app
    if pid(): log("  (hệ thống đã tự gọi lại app sau force-stop)")
    shell(f"am force-stop {PKG}; am start -W -n {PKG}/.MainActivity"); assert has("chế độ an toàn", 10), "tệp đếm lỗi: " + shell(f"cat {f}")[:400]; shot("safe_mode"); tap("Kiểm tra và tải bản cập nhật"); time.sleep(6); shot("safe_update")
    tap("Thử mở lại app"); assert has("Nghe nhạc", 20), "không quay lại được"; shot("safe_back")
step("Chế độ an toàn", t_safe, True)
if f"ANR in {PKG}" in sh("logcat", "-d"): log("CẢNH BÁO: app từng bị treo (ANR)"); hard.append("ANR")
open("shots/report.txt", "w").write("\n".join(rep))
# nhánh thử: in ảnh nhỏ vào nhật ký để xem từ xa
if os.environ.get("SHOTS_IN_LOG"):
    import base64, glob, io
    from PIL import Image
    for f in sorted(glob.glob("shots/*.png")):
        im = Image.open(f).convert("RGB"); im.thumbnail((400, 900)); b = io.BytesIO(); im.save(b, "JPEG", quality=72)
        e = base64.b64encode(b.getvalue()).decode()
        for i in range(0, len(e), 3000): print("IMG|" + os.path.basename(f) + "|" + e[i:i + 3000])
open("shots/logcat.txt", "w").write(sh("logcat", "-d", "-t", "4000"))
print("\n===== KẾT QUẢ =====\n" + "\n".join(rep))
if hard: print("LỖI NẶNG:", hard); sys.exit(1)
