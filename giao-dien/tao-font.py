"""Tải font từ Google Fonts, chỉ giữ chữ Latin và tiếng Việt, ghi vào app/src/main/res/font. Cần: pip install fonttools. Tham số: file OFL-1.1.txt"""
import re, subprocess, sys, urllib.request, os, tempfile
from fontTools.ttLib import TTFont
from fontTools import subset
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/res/font")
F = {"quicksand": [700], "charm": [700], "paytone_one": [400], "chakra_petch": [400, 700], "lexend": [400, 700], "baloo_2": [700], "mali": [700],
     "philosopher": [700], "bangers": [400], "playfair_display": [700], "nunito": [400, 700], "noto_serif": [400, 700], "be_vietnam_pro": [400, 700],
     "literata": [400, 700], "bitter": [400, 700], "lora": [400, 700]}
VN = "àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ"
U = list(range(0x20, 0x180)) + [0x1A0, 0x1A1, 0x1AF, 0x1B0] + list(range(0x1EA0, 0x1EFA)) + list(range(0x300, 0x30A)) + [0x323] + list(range(0x2010, 0x2027)) + [0x20AB, 0x20AC, 0x2022, 0x2026, 0x2032, 0x2033, 0x2039, 0x203A, 0x2212, 0x2122]
lic = []
for n, ws in F.items():
    fam = " ".join(w.capitalize() for w in n.split("_"))
    for w in ws:
        css = urllib.request.urlopen(f"https://fonts.googleapis.com/css2?family={fam.replace(' ', '+')}:wght@{w}").read().decode()
        url = re.findall(r"url\((https://fonts\.gstatic\.com/[^)]+\.ttf)\)", css); assert len(url) == 1, (n, css[:300])
        t = tempfile.mktemp(".ttf"); urllib.request.urlretrieve(url[0], t); f = TTFont(t); assert "fvar" not in f, n
        s = subset.Subsetter(subset.Options(layout_features=["*"], name_IDs=["*"], notdef_outline=True, hinting=False)); s.populate(unicodes=U); s.subset(f)
        miss = [c for c in VN + VN.upper() if ord(c) not in f.getBestCmap()]; assert not miss, (n, miss)
        # font giữ riêng tên gốc (Reserved Font Name): bản đã cắt bớt phải mang tên khác
        if "Reserved Font Name" in (f["name"].getDebugName(0) or ""):
            for r in f["name"].names:
                if r.nameID in (1, 3, 4, 6, 16): r.string = "KyKy" + str(w) + "-" + str(list(F).index(n))
        p = f"{out}/f_{n}_{'dam' if w > 400 or len(ws) == 1 else 'thuong'}.ttf"; f.save(p); print(os.path.basename(p), os.path.getsize(p) // 1024, "KB")
    lic.append(f"{fam}: {f['name'].getDebugName(0)}")
ofl = open(sys.argv[1]).read() if len(sys.argv) > 1 else ""
if ofl: open(os.path.join(out, "../../assets/giay-phep-font.txt"), "w").write("Các font dưới đây dùng theo giấy phép SIL Open Font License 1.1, đã cắt bớt còn chữ Latin và tiếng Việt.\n\n" + "\n".join(lic) + "\n\n" + ofl)
