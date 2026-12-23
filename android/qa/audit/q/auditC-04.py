from aud import *
# Languages, themes, and what survives a restart.
def spanish():
    sh(f"cmd locale set-app-locales {PKG} --locales es-ES"); time.sleep(1); open_(None); shot("spanish home"); tap("All helpers", wait=1, scroll=False); 
    for r in ("collage","voice","translate","safety","vault","mileage","colorvision","fileviewer","autoruns","builder","contacts","paywall","findphone"): open_(r); shot("spanish " + r)
    share("receipt1.jpg","image/jpeg"); shot("spanish share"); sh(f"cmd locale set-app-locales {PKG} --locales ''")
def themes():
    for t in ("Daylight","Midnight","Warm Paper","Neo Pop","Mono","Aurora"):
        open_(None); tap("Settings"); tap("Theme", True); tap(t, wait=2); time.sleep(1); shot("theme settings " + t); down(2); tap("Home", True); shot("theme home " + t); open_("collage"); shot("theme collage " + t); open_("findphone"); shot("theme findphone " + t)
def dark():
    sh("cmd uimode night yes"); open_(None); shot("phone dark mode"); sh("cmd uimode night no")
def widgets():
    log("widgets:", sh(f"dumpsys appwidget | grep -i {PKG}")); log("shortcuts:", sh(f"dumpsys shortcut {PKG} | head -30")); sh("input keyevent HOME"); time.sleep(1); sh("input keyevent HOME"); d.swipe(540,1900,540,500,.2); time.sleep(1.5); h = find("Tenzy", True); h and d.long_click(*h[0].mid, 1.2); time.sleep(1.5); shot("long press icon")
[step(f) for f in (spanish, themes, dark, widgets)]
