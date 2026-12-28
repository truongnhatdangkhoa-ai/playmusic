"""Thử giao diện TV trên máy ảo Android TV, chỉ dùng phím remote (không chạm màn hình).
Bước nào hỏng cũng dừng phát hành; kết quả ghi vào shots/report.txt."""
import glob, json, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
import uiautomator2 as u2
PKG = "com.playmusic.app"
os.makedirs("shots", exist_ok=True)
rep = []; bad = []; n = [0]

def sh(*a):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace"); return r.stdout + r.stderr
def shell(c): return sh("shell", c)
def log(s): print(s, flush=True); rep.append(s)
def pid(): return shell(f"pidof {PKG}").strip()
def shot(name):
    n[0] += 1
    try: d.screenshot(f"shots/{n[0]:02d}_{name}.png")
    except Exception as e: log(f"  (không chụp được {name}: {e})")
def media():
    o = shell("dumpsys media_session"); i = o.find("package=" + PKG); i = i if i >= 0 else o.find(PKG)
    m = re.search(r"state=PlaybackState \{state=(\w+)\(?(\d*)\)?, position=(-?\d+)", o[i:])
    return (m.group(1) in ("3", "PLAYING"), int(m.group(3))) if m else (False, 0)
KEYS = dict(ok=23, up=19, down=20, left=21, right=22, back=4)
def key(k, times=1, wait=0.45):
    for _ in range(times): shell(f"input keyevent {KEYS[k]}"); time.sleep(wait)
def label(e):
    return " | ".join(t for x in e.iter() for t in (x.get("text"), x.get("content-desc")) if t)
def tree(): return ET.fromstring(d.dump_hierarchy().encode())
def focus():
    """chữ của ô đang được chọn"""
    f = [e for e in tree().iter() if e.get("focused") == "true" and e.get("package") == PKG]
    return label(f[-1]) or "(ô không có chữ)" if f else None
def screen(): return label(tree())
def go(k, want, limit=25):
    """bấm một phím tới khi ô có chữ [want] được chọn"""
    seen = []
    for _ in range(limit):
        f = focus(); seen.append(f)
        if f and want in f: return f
        key(k)
    raise AssertionError(f"bấm {k} không tới được '{want}', đã qua: {seen}")
def tab(name):
    """về thanh bên trái rồi mở mục"""
    for _ in range(12):
        f = focus()
        if f in ("Trang chủ | Trang chủ", "Thư viện | Thư viện", "Karaoke | Karaoke", "YouTube | YouTube", "Cài đặt | Cài đặt"): break
        key("left")
    for k in ("up", "down"):
        for _ in range(5):
            if focus() == f"{name} | {name}": key("ok"); time.sleep(1.5); return
            key(k)
    raise AssertionError(f"không tới được mục {name}, đang ở {focus()}")
def find(want):
    """tới ô có chữ [want], dù nó ở trên hay dưới"""
    try: return go("up", want, 8)
    except AssertionError: return go("down", want)
def seed(files):
    """chép dữ liệu thử vào bộ nhớ riêng của app qua gói bài thử"""
    shell("rm -rf /data/local/tmp/pm; mkdir -p /data/local/tmp/pm")
    for a, b in files.items(): print(sh("push", a, "/data/local/tmp/pm/" + b))
    shell("chmod -R 755 /data/local/tmp/pm")
    o = shell(f"am instrument -w -e class {PKG}.TvTest#prepare {PKG}.test/androidx.test.runner.AndroidJUnitRunner"); assert "OK (1 test)" in o, o[-1500:]
    shell(f"am force-stop {PKG}")
def crash():
    o = sh("logcat", "-d", "-b", "crash")
    return o if re.search(r"FATAL EXCEPTION[\s\S]{0,200}Process: " + re.escape(PKG), o) or f">>> {PKG} <<<" in o else ""
def start():
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n {PKG}/.MainActivity"); time.sleep(6)
def step(name, fn):
    try: r = fn(); log(f"OK    {name}" + (f": {r}" if r else ""))
    except Exception as e:
        log(f"FAIL  {name}: {type(e).__name__} {str(e)[:900]}"); shot("fail"); bad.append(name)
        shell(f"am force-stop {PKG}"); start()   # để bước sau không hỏng lây
    c = crash()
    if c: log("CRASH: " + c[:4000]); bad.append("crash: " + name); sh("logcat", "-b", "crash", "-c"); start()

sh("root"); time.sleep(3); sh("wait-for-device"); shell("settings put global hide_error_dialogs 1"); time.sleep(10)
shell("mkdir -p /sdcard/Music")
for i in (1, 2, 3): sh("push", f"ci/media/song{i}.m4a", f"/sdcard/Music/song{i}.m4a")
for i in (1, 2, 3): shell(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/song{i}.m4a")
shell("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(4)
r = sh("install", "-r", "-g", "tv-emulator.apk"); print(r); assert "Success" in r, r
r = sh("install", "-r", "-g", "-t", glob.glob("testapk/**/*.apk", recursive=True)[0]); assert "Success" in r, r
sh("logcat", "-b", "crash", "-c")
d = u2.connect()

def t_launch():
    assert PKG in shell(f"cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER") or \
        PKG in shell("dumpsys package " + PKG), "không có trong màn hình chính của TV"
    start(); time.sleep(4); assert pid(), "app tự đóng"; shot("home"); f = focus(); assert f and "Trang chủ" in f, f"ô được chọn lúc mở: {f}"; return f
step("Mở app, ô đầu tiên được chọn sẵn", t_launch)
def t_walk():
    out = []
    for t in ("Thư viện", "Karaoke", "YouTube", "Cài đặt", "Trang chủ"):
        tab(t); shot("tab"); key("right"); lost = 0; seen = set()
        for _ in range(14):
            f = focus(); lost += f is None; seen.add(f); key("down", wait=0.3)
        shot("tab_down"); assert pid(), "app tự đóng ở " + t; assert not lost, f"{t}: {lost} lần không có ô nào được chọn"; out.append(f"{t} {len(seen)} ô")
        assert len(seen) >= 3, f"{t}: chỉ đi qua {seen}"
    return ", ".join(out)
step("Đi khắp 5 mục bằng remote", t_walk)
def t_play():
    tab("Thư viện"); key("right"); go("down", "Bai Thu Mot"); key("ok"); time.sleep(4); a = media(); assert a[0], a; shot("playing")
    key("right"); f = focus(); assert f and "Tùy chọn" in f, f"nút ⋮ không tới được: {f}"
    key("ok"); time.sleep(1.5); shot("song_menu"); assert "Phát tiếp theo" in screen(); key("down"); assert focus(), "bảng tùy chọn không có ô được chọn"
    key("back"); time.sleep(1); f = focus(); assert f, "đóng bảng xong mất ô được chọn"; return f
step("Phát nhạc, mở menu của bài", t_play)
def t_now():
    for _ in range(12):
        f = focus()
        if f and "Bai Thu" in f and "Phát/Tạm dừng" not in f and "•" not in f: break
        key("left" if f and ("Bài kế" in f or "Phát/Tạm dừng" in f) else "down")
    key("ok"); time.sleep(1.5); shot("now_playing"); assert "ĐANG PHÁT TỪ" in screen(), f"chưa mở Đang phát, ô: {f}"
    f = focus(); assert f and "Phát/Tạm dừng" in f, f"Đang phát phải chọn sẵn nút Phát: {f}"
    key("down", 3); go("left", "Hàng đợi", 6)
    key("right"); f = focus(); assert "Lời bài hát" in f, f; key("ok"); time.sleep(1.5); shot("lyrics"); assert focus(), "Lời bài hát không có ô được chọn"
    key("back"); time.sleep(1); key("back"); time.sleep(1); assert "ĐANG PHÁT TỪ" not in screen(); f = focus(); assert f and "Bai Thu" in f, f"quay về sai chỗ: {f}"; return f
step("Màn hình Đang phát và Lời bài hát", t_now)
def t_kara():
    rows = shell("content query --uri content://media/external/audio/media --projection _id:title")
    sid = re.search(r"_id=(\d+), title=Bai Thu Mot", rows).group(1)
    lrc = []
    for i in range(24):
        words = ("Chiều nay gió nhẹ, qua hiên nhà vắng" if i % 2 == 0 else "Em về ngang phố").split(); b = i * 8; tm = lambda x: f"{int(x // 60):02d}:{x % 60:05.2f}"
        lrc.append(f"[{tm(b)}]" + " ".join(f"<{tm(b + j * 7 / len(words))}>{w}" for j, w in enumerate(words)) + f"<{tm(b + 7.5)}>")
    open("lrc.json", "w").write(json.dumps({"syncedLyrics": "\n".join(lrc)}, ensure_ascii=False))
    open("m.json", "w").write(json.dumps({"id": f"local:{sid}", "title": "Bai Thu Mot", "artist": "CI", "yt": ""}))
    seed({"ci/media/song1.m4a": f"karaoke@local_{sid}.m4a", "m.json": f"karaoke@local_{sid}.json", "lrc.json": f"lyrics@m_local_{sid}.json"}); start()
    tab("Karaoke"); key("right"); find("YouTube"); go("right", "Beat (1)", 5); key("ok"); go("down", " beat", 6); shot("beats")
    go("left", "Hát", 4); key("ok"); time.sleep(3); shot("karaoke")
    # Đang phát thì bảng tự ẩn sau 8 giây, máy ảo chậm đọc không kịp. Bấm OK ở nút Phát để dừng nhạc: bảng đứng yên.
    # Bảng lỡ ẩn trước thì chính cú OK đó mở lại bảng, nên lặp tới khi nhạc dừng.
    for _ in range(6):
        key("ok"); time.sleep(1)
        if not media()[0]: break
    assert not media()[0], "OK không bấm trúng nút Phát/Tạm dừng"; s = screen(); assert "Beat AI" in s, s[:500]
    f = focus(); assert f and "Phát/Tạm dừng" in f, f"ô được chọn lúc mở: {f}"
    go("down", "tông", 4); go("left", "Hạ tông", 6); go("right", "Tăng tông", 4); key("ok", 2); s = screen(); assert "+2" in s, "tông không đổi"; shot("karaoke_tone")
    key("up")
    try: go("left", "Phát/Tạm dừng", 4)
    except AssertionError: go("right", "Phát/Tạm dừng", 5)
    key("ok"); time.sleep(1); assert media()[0], "bấm Phát mà nhạc không chạy lại"
    time.sleep(10); assert "Tăng tông" not in screen(), "bảng điều khiển không tự ẩn"; shot("karaoke_full")
    a = media(); key("right"); time.sleep(1); b = media(); assert b[1] - a[1] > 6000 or b[1] > 10000, f"phải không tua: {a} -> {b}"
    for _ in range(3):   # đọc màn hình có khi lâu hơn 8 giây
        key("ok"); seen = "Tăng tông" in screen(); assert media()[0], "mở bảng làm dừng nhạc"
        if seen: break
        time.sleep(9)
    assert seen, "OK không hiện bảng"
    time.sleep(9); key("ok"); key("back"); time.sleep(1); assert "Tăng tông" not in screen(), "Back không ẩn bảng"; key("back"); time.sleep(1.5)
    f = focus(); assert f and "Hát" in f, f"thoát karaoke quay về sai chỗ: {f}"; return "bảng tự ẩn, đổi tông, tua, thoát được"
step("Karaoke bằng remote", t_kara)
def t_search():
    tab("YouTube"); key("right"); f = focus()
    for _ in range(4):
        if "bấm OK để gõ" in (focus() or ""): break
        key("up")
    assert "bấm OK để gõ" in (focus() or ""), focus(); key("ok"); time.sleep(1); shell("input text nhac"); time.sleep(1); shot("typing"); s = screen(); assert "nhac" in s, s[:300]
    key("back"); time.sleep(1); return focus()
step("Ô tìm kiếm: bấm OK mới gõ", t_search)
def t_video():
    seed({"ci/media/clip.mp4": "cache@clip.mp4"})
    p = subprocess.Popen(["adb", "shell", f"am instrument -w -e class {PKG}.TvTest#videoByRemote {PKG}.test/androidx.test.runner.AndroidJUnitRunner"], stdout=subprocess.PIPE, text=True, errors="replace")
    time.sleep(9); shell("screencap -p /sdcard/v.png"); sh("pull", "/sdcard/v.png", "shots/90_video.png"); o = p.communicate(timeout=180)[0]; print(o); assert "OK (1 test)" in o, o[-1500:]
step("Xem video bằng remote", t_video)

if f"ANR in {PKG}" in sh("logcat", "-d"): log("CẢNH BÁO: app từng bị treo (ANR)")
open("shots/report.txt", "w").write("\n".join(rep)); open("shots/logcat.txt", "w").write(sh("logcat", "-d", "-t", "4000"))
if os.environ.get("SHOTS_IN_LOG"):
    import base64, io
    from PIL import Image
    for f in sorted(glob.glob("shots/*.png")):
        im = Image.open(f).convert("RGB"); im.thumbnail((800, 450)); b = io.BytesIO(); im.save(b, "JPEG", quality=70); e = base64.b64encode(b.getvalue()).decode()
        for i in range(0, len(e), 3000): print("IMG|" + os.path.basename(f) + "|" + e[i:i + 3000])
print("\n===== KẾT QUẢ =====\n" + "\n".join(rep))
if bad: print("HỎNG:", bad); sys.exit(1)
