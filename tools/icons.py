#!/usr/bin/env python3
"""Draws Book Cradle's icons: writes app/src/main/res/drawable/ic_*.xml. Run it again after changing the list."""
import math, os

def gear(teeth=8, outer=10, inner=7.4, hole=3.2):
    pts = []
    for i in range(teeth):
        a = 2 * math.pi * i / teeth
        w = math.pi / teeth
        for r, d in ((inner, -w * .78), (outer, -w * .42), (outer, w * .42), (inner, w * .78)):
            pts.append((12 + r * math.sin(a + d), 12 - r * math.cos(a + d)))
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + "Z " + dot(12, 12, hole)

def dot(x, y, r): return f"M{x-r},{y} a{r},{r} 0 1,0 {2*r},0 a{r},{r} 0 1,0 {-2*r},0Z"

def star(r=9.5, q=4.2):
    return "M" + " L".join(f"{12+(r if i%2==0 else q)*math.sin(i*math.pi/5):.2f},{12.6-(r if i%2==0 else q)*math.cos(i*math.pi/5):.2f}" for i in range(10)) + "Z"

def sun():
    rays = " ".join(f"M{12+7.2*math.sin(a):.2f},{12-7.2*math.cos(a):.2f} L{12+9.8*math.sin(a):.2f},{12-9.8*math.cos(a):.2f}" for a in (i*math.pi/4 for i in range(8)))
    return rays

# name: list of (kind, path); f = filled, s = line, e = filled with holes
ICONS = {
 "back": [("s", "M15,4.5 L7.5,12 L15,19.5")],
 "arrow": [("s", "M20,12 H4.5 M11,5.5 L4.5,12 L11,18.5")],
 "left": [("s", "M14.5,6 L8.5,12 L14.5,18")],
 "right": [("s", "M9.5,6 L15.5,12 L9.5,18")],
 "down": [("s", "M6,9.5 L12,15.5 L18,9.5")],
 "up": [("s", "M6,14.5 L12,8.5 L18,14.5")],
 "drop": [("f", "M6,9 H18 L12,16Z")],
 "close": [("s", "M6,6 L18,18 M18,6 L6,18")],
 "dots": [("f", dot(12, 5, 1.9) + dot(12, 12, 1.9) + dot(12, 19, 1.9))],
 "dots_flat": [("f", dot(5, 12, 1.7) + dot(12, 12, 1.7) + dot(19, 12, 1.7))],
 "menu": [("s", "M3,6 H21 M3,12 H21 M3,18 H21")],
 "search": [("s", dot(10, 10, 6) + " M14.6,14.6 L20.5,20.5")],
 "filter": [("s", "M3.5,4.5 H20.5 L14,12.5 V18.5 L10,20.5 V12.5Z")],
 "gear": [("e", gear())],
 "speak": [("f", "M3,9 V15 H7 L12.5,20 V4 L7,9Z"), ("s", "M15.5,8.5 Q18,12 15.5,15.5 M18,5.5 Q22.8,12 18,18.5")],
 "scroll": [("f", "M12,2.5 L17.5,8.7 H6.5Z M12,21.5 L6.5,15.3 H17.5Z" + dot(12, 12, 1.9))],
 "chapters": [("s", "M8,6 H21 M8,12 H21 M8,18 H21"), ("f", dot(3.7, 6, 1.4) + dot(3.7, 12, 1.4) + dot(3.7, 18, 1.4))],
 "stop": [("f", "M5,5 H19 V19 H5Z")],
 "play": [("f", "M7,4 L20,12 L7,20Z")],
 "pause": [("f", "M6,4 H10 V20 H6Z M14,4 H18 V20 H14Z")],
 "rewind": [("f", "M12,5 V19 L2.5,12Z M21.5,5 V19 L12,12Z")],
 "forward": [("f", "M12,5 V19 L21.5,12Z M2.5,5 V19 L12,12Z")],
 "first": [("f", "M4,5 H6.4 V19 H4Z M20,5 V19 L8,12Z")],
 "last": [("f", "M17.6,5 H20 V19 H17.6Z M4,5 V19 L16,12Z")],
 "reset": [("s", "M5.2,8.2 A8,8 0 1,1 4,12.5 M4.5,3.5 V8.7 H9.7")],
 "minus": [("s", "M5,12 H19")],
 "plus": [("s", "M5,12 H19 M12,5 V19")],
 "share": [("s", "M6.5,6.5 L12,17.5 L17.5,6.5"), ("f", dot(6, 5.5, 2.5) + dot(18, 5.5, 2.5) + dot(12, 18.5, 2.5))],
 "book": [("f", "M2.5,5 Q7.5,3.4 11.3,5.8 V20 Q7.5,17.8 2.5,19Z M21.5,5 Q16.5,3.4 12.7,5.8 V20 Q16.5,17.8 21.5,19Z")],
 "recent": [("s", "M5.2,8.2 A8,8 0 1,1 4,12.5 M4.5,3.5 V8.7 H9.7 M12,7.5 V12.5 L15.5,14.5")],
 "shelf": [("f", "M3,4 H7 V20 H3Z M8.5,4 H12.5 V20 H8.5Z M13.8,5.2 L17.4,4.2 L21.6,19 L18,20Z")],
 "files": [("e", "M5,2.5 H14 L19.5,8 V21.5 H5Z M8,11 V12.6 H16.5 V11Z M8,14.2 V15.8 H16.5 V14.2Z M8,17.4 V19 H13.5 V17.4Z")],
 "globe": [("s", dot(12, 12, 9) + " M3,12 H21 M12,3 Q5.5,12 12,21 M12,3 Q18.5,12 12,21")],
 "bookmarks": [("e", "M5,2.5 H19 V21.5 H5Z M12,4.5 V11.5 L14.25,9.8 L16.5,11.5 V4.5Z")],
 "bookmark": [("f", "M6,3 H18 V21.5 L12,17 L6,21.5Z")],
 "info": [("e", dot(12, 12, 9.5) + "M10.9,10.4 V17.5 H13.1 V10.4Z M10.9,6.6 V8.8 H13.1 V6.6Z")],
 "sun": [("f", dot(12, 12, 4.6)), ("s", sun())],
 "moon": [("f", "M13.5,2.8 A9.4,9.4 0 1,0 21,15 A8.2,8.2 0 0,1 13.5,2.8Z")],
 "power": [("s", "M7,6.2 A8,8 0 1,0 17,6.2 M12,3 V12")],
 "calendar": [("s", "M4,5.5 H20 V20 H4Z M4,10 H20 M8,3 V7 M16,3 V7")],
 "picture": [("e", "M3,4 H21 V20 H3Z M5.5,17.5 H18.7 L14.4,11.5 L11.2,15.6 L9,13Z")],
 "folder": [("s", "M3,6 H9.5 L11.5,8.5 H21 V19 H3Z")],
 "star": [("f", star())],
 "rows": [("s", "M4,7 H20 M4,12 H20 M4,17 H20")],
 "grid": [("f", "M4,4 H11 V11 H4Z M13,4 H20 V11 H13Z M4,13 H11 V20 H4Z M13,13 H20 V20 H13Z")],
 "covers": [("f", "M7.5,4 H16.5 V20 H7.5Z M3,6 H5.5 V18 H3Z M18.5,6 H21 V18 H18.5Z")],
 "sort": [("s", "M7.5,20 V4.5 M3.8,8.2 L7.5,4.5 L11.2,8.2 M16.5,4 V19.5 M12.8,15.8 L16.5,19.5 L20.2,15.8")],
 "check": [("s", "M4.5,12.5 L9.8,17.8 L19.5,6.5")],
 "page": [("e", "M5,2.5 H14 L19.5,8 V21.5 H5Z" + dot(12.2, 14.2, 4) + dot(12.2, 14.2, 2.1))],
 "lock": [("e", "M5,10.5 H19 V21 H5Z" + dot(12, 15.6, 1.7)), ("s", "M8,10.5 V7.5 A4,4 0 0,1 16,7.5 V10.5")],
 "unlock": [("e", "M5,10.5 H19 V21 H5Z" + dot(12, 15.6, 1.7)), ("s", "M8,10.5 V7.5 A4,4 0 0,1 15.6,5.9")],
 "download": [("s", "M12,3.5 V15 M7,10.5 L12,15.5 L17,10.5 M4.5,20 H19.5")],
 "trash": [("s", "M4.5,6.5 H19.5 M9,6.5 V4 H15 V6.5 M6.5,6.5 L7.5,20.5 H16.5 L17.5,6.5")],
 "font": [("s", "M3,19 L9,5 L15,19 M5.2,14 H12.8 M15.5,19 L18.7,11.5 L22,19 M16.7,16.4 H20.8")],
 "rotate": [("s", "M8.5,3.5 L20.5,15.5 L15.5,20.5 L3.5,8.5Z M14,3 Q20.5,3.5 21,10 M10,21 Q3.5,20.5 3,14")],
 "clear": [("e", dot(12, 12, 9) + "M8.2,6.9 L6.9,8.2 L10.7,12 L6.9,15.8 L8.2,17.1 L12,13.3 L15.8,17.1 L17.1,15.8 L13.3,12 L17.1,8.2 L15.8,6.9 L12,10.7Z")],
 "tag": [("e", "M3,3 H12 L21.5,12.5 L12.5,21.5 L3,12Z" + dot(7.3, 7.3, 1.6))],
}
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/res/drawable")
for name, parts in ICONS.items():
    x = ['<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">']
    for kind, d in parts:
        if kind == "s": x.append(f'    <path android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}" />')
        else: x.append(f'    <path android:fillColor="#FFFFFFFF"{" android:fillType=" + chr(34) + "evenOdd" + chr(34) if kind == "e" else ""} android:pathData="{d}" />')
    x.append("</vector>\n")
    open(f"{out}/ic_{name}.xml", "w").write("\n".join(x))
print(len(ICONS), "icons")
