from aud import *
sh("wm size; settings get secure navigation_mode"); log(sh("wm size; wm density; settings get secure navigation_mode; getprop ro.build.version.release"))
sh("input keyevent HOME"); time.sleep(1); d.swipe(540, 1900, 540, 500, .2); time.sleep(2); shot("launcher icons")
def first_open():
    stop(); sh(f"am start -W -n {ACT}"); time.sleep(5); shot("first open"); tap("Photos and space"); tap("Documents and PDFs"); shot("welcome two chosen"); tap("Start", True); time.sleep(2); shot("home locked")
def tabs():
    up(); shot("home scrolled"); tap("All helpers"); shot("all helpers"); 
    for s in ("Camera","Photos","Video","Documents","Audio","Words","Everyday","Phone"):
        tap(s, scroll=False); shot("all " + s); up(); shot("all " + s + " end"); d.click(80, 190); time.sleep(1)
        if not has("Find a helper"): back()
    tap("My stuff"); shot("my stuff"); up(); shot("my stuff end"); tap("Settings"); shot("settings"); up(2); shot("settings end"); down(3)
def theme():
    tap("Theme"); shot("themes"); up(); shot("themes end")
def business():
    down(3); tap("I run a small business"); shot("business on"); tap("Home", True); shot("home business"); tap("All helpers"); up(); shot("helpers business"); tap("Business"); shot("business shelf")
def pro():
    open_(None, pro=False); tap("Settings"); tap("Tenzy Pro"); time.sleep(2); shot("paywall"); up(); shot("paywall end"); back(); open_("collage", pro=False); shot("locked tool")
[step(f) for f in (first_open, tabs, theme, business, pro)]
