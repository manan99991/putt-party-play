from aud import *
# Photo tools with real pictures: first page, midway, result.
def collage():
    open_("collage"); shot("collage first"); tap("Choose photos"); allow(); pick(["person1.jpg","cat.jpg","coffee.jpg","receipt1.jpg"]); time.sleep(4); shot("collage picked"); up(); shot("collage options"); up(2); shot("collage foot"); tap("Make"); until(["Your collage is ready","Save to Photos"], 60); shot("collage done"); tap("Save to Photos"); time.sleep(2); shot("collage saved"); tap("Share", True); time.sleep(2); shot("collage share sheet"); back(); shot("collage after share")
def faceemoji():
    open_("faceemoji"); shot("faceemoji first"); tap("Choose a photo"); allow(); pick(["person1.jpg"]); until(["Cover all","Couldn't","No face"], 40); shot("faceemoji picked"); up(); shot("faceemoji lower"); tap("Make"); time.sleep(5); shot("faceemoji made")
def meme():
    open_("meme"); shot("meme first"); tap("Choose a photo"); allow(); pick(["cat.jpg"]); time.sleep(6); shot("meme picked"); tap("Write funny lines"); time.sleep(8); shot("meme ideas"); up(); shot("meme lower"); up(); shot("meme foot")
def comic():
    open_("comicstrip"); shot("comic first"); tap("Choose photos"); allow(); pick(["person1.jpg"]); time.sleep(8); shot("comic picked"); up(); shot("comic lower"); up(2); tap("Make"); time.sleep(5); shot("comic made")
def scenes():
    open_("scenes"); shot("scenes first"); tap("Choose a photo of someone"); allow(); pick(["person1.jpg"]); time.sleep(20); shot("scenes picked"); up(); shot("scenes lower"); tap("Surprise me"); time.sleep(6); shot("scenes surprise")
def sticker():
    open_("sticker"); shot("sticker first"); tap("Choose photos"); allow(); pick(["person1.jpg","cat.jpg"]); time.sleep(20); shot("sticker picked"); up(); shot("sticker lower"); up(); shot("sticker foot"); down(3); tap("Animated"); time.sleep(6); shot("sticker animated")
[step(f) for f in (collage, faceemoji, meme, comic, scenes, sticker)]
