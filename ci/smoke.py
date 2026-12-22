"""Mở thử app trên máy ảo trước khi phát hành.
Lỗi nặng (app tự đóng, không mở được, chế độ an toàn hỏng) => dừng phát hành.
Các chức năng khác được thử và ghi kết quả vào shots/report.txt."""
import os, re, subprocess, sys, time, traceback
import uiautomator2 as u2
PKG = "com.playmusic.app"
FULL = bool(os.environ.get("SHOTS_IN_LOG"))
os.makedirs("shots", exist_ok=True)
rep = []; hard = []

def sh(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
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
def step(name, fn, critical=False):
    try:
        r = fn(); log(f"OK    {name}" + (f": {r}" if r else ""))
    except Exception as e:
        log(f"FAIL  {name}: {type(e).__name__} {str(e)[:300]}"); shot("fail_" + re.sub(r"\W+", "_", name)[:30])
        if critical: hard.append(name)
    c = fatal()
    if c:
        log("CRASH trong bước: " + name + "\n" + c[-5000:]); hard.append("crash: " + name)
        sh("logcat", "-b", "crash", "-c"); start()
def find(t, tries=40):
    """cuộn xuống tới khi thấy chữ"""
    for _ in range(tries):
        if d(textContains=t).exists and d(textContains=t)[0].info["bounds"]["bottom"] < 1650: return
        d.swipe(540, 1450, 540, 950, 0.9); time.sleep(0.5)
    raise AssertionError(f"cuộn không thấy '{t}'")
def start():
    shell(f"am start -W -n {PKG}/.MainActivity"); time.sleep(6)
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
    start(); assert pid(), "tiến trình không còn"; assert has("Trang chủ", 20), "không thấy giao diện"
    shot("home"); time.sleep(12); assert pid(), "app tự đóng sau khi mở"
step("Mở app", t_launch, True)
def t_tabs():
    for t in ("Thư viện", "Karaoke", "YouTube", "Cài đặt", "Trang chủ"):
        tap(t, exact=True); time.sleep(1.5); shot("tab_" + str(n[0])); assert pid(), t
step("Mở 5 tab", t_tabs, True)
def t_play():
    tap("Thư viện", exact=True); tap("Bai Thu Mot"); time.sleep(4); a = media(); time.sleep(2); b = media()
    assert b[0] == "PLAYING", (a, b); shot("playing"); return f"{a} -> {b}"
step("Phát nhạc trên máy", t_play, True)
def t_speed():
    d(textContains="Bai Thu Mot")[-1].click() if d(textContains="Bai Thu Mot").count > 1 else tap("Bai Thu Mot")
    time.sleep(1.5); shot("now_playing"); tap("Thêm", exact=True); tap("Tốc độ phát"); tap("1.5x", exact=True); time.sleep(1); shot("speed")
    s = media(); tap("1x", exact=True); d.press("back"); time.sleep(1); assert abs(s[2] - 1.5) < .01, s; return s
step("Tốc độ phát 1.5x", t_speed)
def t_set():
    d.press("back"); time.sleep(1); tap("Cài đặt", exact=True)
    find("Cân bằng âm lượng"); tap("Cân bằng âm lượng")
    find("4 giây"); shot("settings_quality"); tap("4 giây", exact=True)
    find("Nhớ tạm nhạc"); time.sleep(1); shot("settings_cache")
    find("Nhật ký lỗi"); shot("settings_crash"); time.sleep(3); assert pid()
step("Cài đặt mới (cân bằng, chuyển mượt, bộ nhớ tạm)", t_set)

# đặt sẵn một beat để thử hát và thu âm (máy ảo không chạy được mô hình tách giọng đủ nhanh)
def t_kara():
    rows = shell("content query --uri content://media/external/audio/media --projection _id:title")
    sid = re.search(r"_id=(\d+), title=Bai Thu Mot", rows).group(1)
    base = f"/data/data/{PKG}/files/karaoke"; own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    shell(f"mkdir -p {base}"); sh("push", "ci/media/song1.m4a", f"{base}/local_{sid}.m4a")
    shell(f"""echo '{{"id":"local:{sid}","title":"Bai Thu Mot","artist":"CI","yt":""}}' > {base}/local_{sid}.json""")
    shell(f"chown -R {own} {base}; restorecon -R {base}")
    shell(f"am force-stop {PKG}"); start(); tap("Karaoke", exact=True); tap("Beat (1)"); shot("beats"); tap("Hát", exact=True); time.sleep(3); shot("karaoke")
    assert has("Beat AI"), "không có nút Beat AI"
    tap("Tăng tông", exact=True); tap("Tăng tông", exact=True); tap("Lời sớm hơn", exact=True); time.sleep(1); shot("karaoke_tone")
    t = d.dump_hierarchy(); assert "+2" in t, "tông không đổi"; assert "0.25s" in t or "0,25s" in t, "lời không đổi"
    s = media(); assert s[0] == "PLAYING", s; return s
step("Karaoke: beat, đổi tông, chỉnh lời", t_kara)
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
    tap("Karaoke", exact=True); tap("Trên máy", exact=True); time.sleep(1); shot("kara_local")
    assert d(textContains="Bai Thu Ba").wait(timeout=15); y = d(textContains="Bai Thu Ba")[0].info["bounds"]; my = (y["top"] + y["bottom"]) // 2
    btn = min((b for b in d(description="Tùy chọn")), key=lambda b: abs((b.info["bounds"]["top"] + b.info["bounds"]["bottom"]) // 2 - my))
    btn.click(); time.sleep(1); tap("Tạo beat AI"); time.sleep(2); d.press("home"); time.sleep(3)
    assert "WorkService" in shell(f"dumpsys activity services {PKG}"), "dịch vụ nền không chạy"
    d.open_notification(); time.sleep(2); shot("beat_notification"); d.press("back"); shell(f"am kill {PKG}")
    t0 = time.time()
    while time.time() - t0 < 420:
        if len([l for l in shell(f"ls /data/data/{PKG}/files/karaoke").split() if l.endswith(".m4a")]) >= 2: break
        time.sleep(5)
    else: raise AssertionError("chưa xong sau 7 phút: " + shell(f"ls -la /data/data/{PKG}/files/karaoke /data/data/{PKG}/files/karaoke-model"))
    took = int(time.time() - t0); time.sleep(3); assert "WorkService" not in shell(f"dumpsys activity services {PKG}"), "dịch vụ nền không tự tắt"
    d.open_notification(); time.sleep(2); shot("beat_done"); d.press("back"); start(); return f"{took} giây"
if FULL: step("Tách beat khi app chạy nền", t_beat)
def ytsearch(q):
    shell(f"am force-stop {PKG}"); start(); tap("YouTube", exact=True); time.sleep(3); e = d(className="android.widget.EditText")
    e.click(); e.set_text(q); d.press("enter"); time.sleep(10); d.press("back") if d(packageName="com.google.android.inputmethod.latin").exists else None; time.sleep(1)
def t_cache():
    ytsearch("me at the zoo"); shot("yt_result"); d(textContains="Nghe thử")[0].click(); time.sleep(11); shot("yt_play"); a = media()
    d(textContains="Nghe thử")[0].click(); time.sleep(4); b = media(); d.click(300, 1900); time.sleep(2); shot("yt_replay")
    t = d.dump_hierarchy(); assert "Đã nhớ trên máy" in t, f"không phát từ bộ nhớ tạm; lần 1 {a}, lần 2 {b}; " + " ".join(re.findall(r"[^\"]*(?:lấy link|thất bại|Không)[^\"]*", t)); return str(b)
if FULL: step("YouTube: nghe lại từ bộ nhớ tạm", t_cache)
def t_pip():
    ytsearch("big buck bunny"); d(description="Tùy chọn")[0].click(); time.sleep(1); tap("Xem video"); time.sleep(16); shot("video")
    d.press("home"); time.sleep(4); shot("pip"); w = shell("dumpsys activity activities"); pinned = "pinned" in w
    start(); shot("pip_back"); assert pinned, "không vào chế độ thu nhỏ"; assert has("Chất lượng"), "không trở lại màn hình video"
if FULL: step("Video thu nhỏ ngoài app", t_pip)
def t_bg():
    d.press("home"); time.sleep(3); assert pid(); shell(f"am start -n {PKG}/.MainActivity"); time.sleep(3); assert pid(); shot("back_again")
step("Ra ngoài rồi mở lại", t_bg, True)
def t_safe():
    shell(f"am force-stop {PKG}"); f = f"/data/data/{PKG}/shared_prefs/crashguard.xml"
    ver = re.search(r"versionCode=(\d+)", shell("dumpsys package " + PKG)).group(1); own = shell(f"stat -c %u:%g /data/data/{PKG}/files").strip()
    shell(f"""echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="early" value="2" /><int name="ver" value="{ver}" /></map>' > {f}; chown {own} {f}; restorecon {f}""")
    shell(f"am start -W -n {PKG}/.MainActivity"); assert has("chế độ an toàn", 10); shot("safe_mode"); tap("Kiểm tra và tải bản cập nhật"); time.sleep(6); shot("safe_update")
    tap("Thử mở lại app"); assert has("Trang chủ", 20), "không quay lại được"; shot("safe_back")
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
