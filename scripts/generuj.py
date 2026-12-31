#!/usr/bin/env python3
"""Z tabulky Draw.KINDS vytvoří třídy widgetů, jejich popisy v res/xml, texty a manifest. Spustit po přidání widgetu."""
import re, pathlib
R = pathlib.Path(__file__).resolve().parent.parent / "app/src/main"
src = (R / "java/cz/marek/healthforge/Draw.kt").read_text()
K = re.findall(r'Kind\("(\w+)", "([^"]+)", "([^"]+)", (\d), (\d), "(\w+)"', src)
cls = lambda i: "W" + "".join(x.capitalize() for x in i.split("_"))
W = {1: 40, 2: 110, 3: 180, 4: 250}
for d in ("xml", "layout", "drawable", "drawable-nodpi", "values", "mipmap-anydpi-v26"): (R / "res" / d).mkdir(parents=True, exist_ok=True)
(R / "java/cz/marek/healthforge/Classes.kt").write_text("package cz.marek.healthforge\n\n// Vytváří scripts/generuj.py, neupravovat ručně.\n" + "".join(f'class {cls(i)} : Wid("{i}")\n' for i, *_ in K)
    + "\nval CLASSES: Map<String, Class<out Wid>> = mapOf(" + ", ".join(f'"{i}" to {cls(i)}::class.java' for i, *_ in K) + ")\n")
for i, n, t, w, h, g in K:
    w, h = int(w), int(h)
    prev = f' android:previewImage="@drawable/nahled_{i}"' if (R / f"res/drawable-nodpi/nahled_{i}.png").exists() else ""
    (R / f"res/xml/{i}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools"
    android:minWidth="{W[w]}dp" android:minHeight="{W[h]}dp" android:minResizeWidth="{min(W[w], 180) if w == 4 else W[w]}dp" android:minResizeHeight="{W[h]}dp"
    android:targetCellWidth="{w}" android:targetCellHeight="{h}" android:resizeMode="horizontal|vertical" android:widgetCategory="home_screen"
    android:initialLayout="@layout/widget"{prev} android:description="@string/{i}_popis"
    android:configure="cz.marek.healthforge.WidgetConfig" android:widgetFeatures="reconfigurable|configuration_optional" android:updatePeriodMillis="1800000" tools:targetApi="31" />
''')
(R / "res/values/widgety.xml").write_text('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + "".join(f'    <string name="{i}">{n}</string>\n    <string name="{i}_popis">{t}</string>\n' for i, n, t, *_ in K) + "</resources>\n")
m = R / "AndroidManifest.xml"; s = m.read_text()
rec = "".join(f'''        <receiver android:name=".{cls(i)}" android:exported="false" android:label="@string/{i}">
            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>
            <meta-data android:name="android.appwidget.provider" android:resource="@xml/{i}" />
        </receiver>
''' for i, *_ in K)
s = re.sub(r"(<!-- widgety -->\n).*?( *<!-- /widgety -->)", lambda x: x[1] + rec + x[2], s, flags=re.S)
m.write_text(s); print(len(K), "widgetů")
