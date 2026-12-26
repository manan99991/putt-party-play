# id: (want, [english core phrasings], {lang: [phrases]})
I = {
"trim": ("video|+videoTrim", ["cut the first ten seconds off my video","trim the start of this clip","shorten my video"],
  {"es":["recortar el principio de mi vídeo"],"fr":["couper le début de ma vidéo"],"de":["den Anfang meines Videos abschneiden"],"it":["tagliare l'inizio del mio video"],"pt":["cortar o início do meu vídeo"],"hi":["मेरे वीडियो की शुरुआत काटो"],"ja":["動画の最初をカットして"],"zh":["剪掉视频的开头"]}),
"mute": ("video|+videoMute", ["take the sound out of my video","mute this clip","remove the audio from a video"],
  {"es":["quitar el sonido del vídeo"],"fr":["enlever le son de la vidéo"],"de":["den Ton aus dem Video entfernen"],"it":["togliere l'audio dal video"],"pt":["tirar o som do vídeo"],"hi":["वीडियो की आवाज़ हटाओ"],"ja":["動画の音を消して"],"zh":["把视频静音"]}),
"vshrink": ("video|fitit|shrinkvideos|post|+videoShrink", ["make my video smaller to send on whatsapp","shrink this video","compress a video"],
  {"es":["hacer mi vídeo más pequeño"],"fr":["réduire la taille de ma vidéo"],"de":["mein Video verkleinern"],"it":["rimpicciolire il mio video"],"pt":["diminuir o tamanho do vídeo"],"hi":["वीडियो का साइज़ छोटा करो"],"ja":["動画のサイズを小さくして"],"zh":["压缩我的视频"]}),
"gif": ("video|animate|+videoGif", ["make a gif from my video","turn this clip into a gif"],
  {"es":["hacer un gif de mi vídeo"],"fr":["faire un gif avec ma vidéo"],"de":["ein GIF aus meinem Video machen"],"it":["fare una gif dal mio video"],"pt":["fazer um gif do meu vídeo"],"hi":["वीडियो से gif बनाओ"],"ja":["動画からGIFを作って"],"zh":["把视频做成gif"]}),
"cutout": ("studio|+cutout", ["remove the background from this photo","cut me out of the picture","white background for my photo"],
  {"es":["quitar el fondo de la foto"],"fr":["enlever l'arrière-plan de la photo"],"de":["den Hintergrund vom Foto entfernen"],"it":["rimuovere lo sfondo dalla foto"],"pt":["remover o fundo da foto"],"hi":["फोटो का बैकग्राउंड हटाओ"],"ja":["写真の背景を消して"],"zh":["去掉照片的背景"]}),
"enhance": ("studio|+enhance", ["make my dark photo brighter","sharpen a blurry picture","improve the quality of this photo"],
  {"es":["mejorar la calidad de la foto"],"fr":["améliorer la qualité de la photo"],"de":["die Fotoqualität verbessern"],"it":["migliorare la qualità della foto"],"pt":["melhorar a qualidade da foto"],"hi":["फोटो की क्वालिटी बढ़ाओ"],"ja":["写真の画質を良くして"],"zh":["提高照片清晰度"]}),
"passport": ("studio|+passportPhoto", ["make a passport photo","id photo from a selfie"],
  {"es":["hacer una foto de pasaporte"],"fr":["faire une photo d'identité"],"de":["ein Passfoto machen"],"it":["fare una foto tessera"],"pt":["fazer uma foto de passaporte"],"hi":["पासपोर्ट फोटो बनाओ"],"ja":["パスポート写真を作って"],"zh":["做一张护照照片"]}),
"sticker": ("sticker|+sticker", ["make a sticker of my dog","turn my face into a whatsapp sticker"],
  {"es":["hacer un sticker de mi perro"],"fr":["faire un autocollant de mon chien"],"de":["einen Sticker von meinem Hund machen"],"it":["fare uno sticker del mio cane"],"pt":["fazer uma figurinha do meu cachorro"],"hi":["मेरे कुत्ते का स्टिकर बनाओ"],"ja":["犬のステッカーを作って"],"zh":["把我的狗做成贴纸"]}),
"meme": ("meme|+meme", ["make a meme","put text on a picture","write happy birthday on my photo"],
  {"es":["hacer un meme"],"fr":["faire un mème"],"de":["ein Meme machen"],"it":["fare un meme"],"pt":["fazer um meme"],"hi":["एक मीम बनाओ"],"ja":["ミームを作って"],"zh":["做一个表情包"]}),
"collage": ("collage", ["make a collage of four photos","put two photos side by side"],
  {"es":["hacer un collage con mis fotos"],"fr":["faire un collage de mes photos"],"de":["eine Collage aus meinen Fotos machen"],"it":["fare un collage con le mie foto"],"pt":["fazer uma colagem com minhas fotos"],"hi":["मेरी फोटो का कोलाज बनाओ"],"ja":["写真のコラージュを作って"],"zh":["把照片拼成一张"]}),
"faces": ("scrub|faceemoji|+hideSensitive|+emojiFaces", ["hide the faces in this photo","blur my kids' faces before posting"],
  {"es":["ocultar las caras en la foto"],"fr":["cacher les visages sur la photo"],"de":["die Gesichter auf dem Foto verstecken"],"it":["nascondere i volti nella foto"],"pt":["esconder os rostos na foto"],"hi":["फोटो में चेहरे छिपाओ"],"ja":["写真の顔を隠して"],"zh":["把照片里的脸遮住"]}),
"location": ("scrub|+stripLocation", ["remove the location from my photos","take the metadata off this picture"],
  {"es":["quitar la ubicación de mis fotos"],"fr":["supprimer la localisation de mes photos"],"de":["den Standort aus meinen Fotos entfernen"],"it":["togliere la posizione dalle mie foto"],"pt":["remover a localização das minhas fotos"],"hi":["मेरी फोटो से लोकेशन हटाओ"],"ja":["写真の位置情報を消して"],"zh":["删除照片里的位置信息"]}),
"heic": ("formatfix|+convertImage", ["convert heic to jpg","change this photo to png"],
  {"es":["convertir heic a jpg"],"fr":["convertir heic en jpg"],"de":["HEIC in JPG umwandeln"],"it":["convertire heic in jpg"],"pt":["converter heic para jpg"],"hi":["heic को jpg में बदलो"],"ja":["HEICをJPGに変換して"],"zh":["把heic转成jpg"]}),
"scanpdf": ("scan|+photoPdf", ["scan this document to pdf","turn a photo of a paper into a clean pdf"],
  {"es":["escanear un documento a pdf"],"fr":["scanner un document en pdf"],"de":["ein Dokument als PDF scannen"],"it":["scansionare un documento in pdf"],"pt":["digitalizar um documento em pdf"],"hi":["दस्तावेज़ को पीडीएफ में स्कैन करो"],"ja":["書類をPDFにスキャンして"],"zh":["把文件扫描成pdf"]}),
"pdfsign": ("pdfsign|+stamp", ["sign this pdf","add my signature to the contract"],
  {"es":["firmar este pdf"],"fr":["signer ce pdf"],"de":["dieses PDF unterschreiben"],"it":["firmare questo pdf"],"pt":["assinar este pdf"],"hi":["इस पीडीएफ पर साइन करो"],"ja":["このPDFに署名して"],"zh":["在这个pdf上签名"]}),
"pdflock": ("pdfprotect|+pdfLock", ["put a password on my pdf","lock this pdf with a password"],
  {"es":["poner contraseña a mi pdf"],"fr":["mettre un mot de passe sur mon pdf"],"de":["ein Passwort auf mein PDF setzen"],"it":["mettere una password al mio pdf"],"pt":["colocar senha no meu pdf"],"hi":["मेरी पीडीएफ पर पासवर्ड लगाओ"],"ja":["PDFにパスワードをかけて"],"zh":["给我的pdf加密码"]}),
"pdfshrink": ("fitit|+pdfShrink", ["make this pdf smaller to email","compress my pdf under 1 mb"],
  {"es":["reducir el tamaño de mi pdf"],"fr":["compresser mon pdf"],"de":["mein PDF verkleinern"],"it":["comprimere il mio pdf"],"pt":["comprimir meu pdf"],"hi":["मेरी पीडीएफ छोटी करो"],"ja":["PDFを圧縮して"],"zh":["压缩我的pdf"]}),
"pdfpages": ("pdfpages|+pdfPages", ["delete a page from my pdf","reorder the pages of this pdf"],
  {"es":["borrar una página del pdf"],"fr":["supprimer une page du pdf"],"de":["eine Seite aus dem PDF löschen"],"it":["eliminare una pagina dal pdf"],"pt":["apagar uma página do pdf"],"hi":["पीडीएफ से एक पेज हटाओ"],"ja":["PDFのページを削除して"],"zh":["删除pdf的一页"]}),
"readaloud": ("seeread|+readAloud", ["read this letter out loud","read this pdf aloud to me","listen to this article"],
  {"es":["leer este texto en voz alta"],"fr":["lire ce texte à voix haute"],"de":["diesen Text vorlesen"],"it":["leggere questo testo ad alta voce"],"pt":["ler este texto em voz alta"],"hi":["यह टेक्स्ट ज़ोर से पढ़ो"],"ja":["この文章を読み上げて"],"zh":["朗读这段文字"]}),
"magnify": ("seeread|+readText", ["the print is too tiny to read","magnify the small print"],
  {"es":["ampliar la letra pequeña"],"fr":["agrandir les petits caractères"],"de":["das Kleingedruckte vergrößern"],"it":["ingrandire la scritta piccola"],"pt":["ampliar a letra pequena"],"hi":["छोटे अक्षर बड़े करो"],"ja":["小さい文字を拡大して"],"zh":["放大小字"]}),
"translate": ("translate|+translate", ["translate this sign","what does this say in english","translate a photo of text"],
  {"es":["traducir este cartel"],"fr":["traduire ce panneau"],"de":["dieses Schild übersetzen"],"it":["tradurre questo cartello"],"pt":["traduzir esta placa"],"hi":["इस बोर्ड का अनुवाद करो"],"ja":["この看板を翻訳して"],"zh":["翻译这个标志"]}),
"menu": ("menu|translate|+translate", ["translate the dishes on this menu","which dish on this menu has no nuts"],
  {"es":["traducir este menú"],"fr":["traduire ce menu"],"de":["diese Speisekarte übersetzen"],"it":["tradurre questo menù"],"pt":["traduzir este cardápio"],"hi":["इस मेन्यू का अनुवाद करो"],"ja":["このメニューを翻訳して"],"zh":["翻译这个菜单"]}),
"voicenote": ("voicenotes|+speechText", ["write down what I say","turn my voice memo into text","dictate a note"],
  {"es":["pasar mi nota de voz a texto"],"fr":["transcrire ma note vocale"],"de":["meine Sprachnotiz in Text umwandeln"],"it":["trascrivere la mia nota vocale"],"pt":["transcrever minha nota de voz"],"hi":["मेरी वॉइस नोट को टेक्स्ट में बदलो"],"ja":["ボイスメモを文字にして"],"zh":["把语音备忘录转成文字"]}),
"meeting": ("meetingnotes|+actionItems", ["who has to do what from this meeting recording","summary of the meeting I recorded"],
  {"es":["resumen de la reunión grabada"],"fr":["résumé de la réunion enregistrée"],"de":["Zusammenfassung der aufgenommenen Besprechung"],"it":["riassunto della riunione registrata"],"pt":["resumo da reunião gravada"],"hi":["रिकॉर्ड की गई मीटिंग का सारांश"],"ja":["録音した会議の要約"],"zh":["录音会议的总结"]}),
"noise": ("audioclean", ["remove background noise from my recording","make my recording louder and clearer"],
  {"es":["quitar el ruido de fondo de la grabación"],"fr":["enlever le bruit de fond de l'enregistrement"],"de":["Hintergrundgeräusche aus der Aufnahme entfernen"],"it":["togliere il rumore di fondo dalla registrazione"],"pt":["remover o ruído de fundo da gravação"],"hi":["रिकॉर्डिंग से शोर हटाओ"],"ja":["録音の雑音を消して"],"zh":["去掉录音的背景噪音"]}),
"ringtone": ("ringtone", ["make a ringtone from this song","use this song when someone calls me"],
  {"es":["hacer un tono de llamada con esta canción"],"fr":["faire une sonnerie avec cette chanson"],"de":["einen Klingelton aus diesem Lied machen"],"it":["fare una suoneria con questa canzone"],"pt":["fazer um toque com esta música"],"hi":["इस गाने से रिंगटोन बनाओ"],"ja":["この曲で着信音を作って"],"zh":["用这首歌做铃声"]}),
"voicechange": ("soundboard|+voiceChange", ["make my voice sound like a robot","make my voice deeper"],
  {"es":["cambiar mi voz a robot"],"fr":["transformer ma voix en robot"],"de":["meine Stimme wie einen Roboter klingen lassen"],"it":["far sembrare la mia voce un robot"],"pt":["deixar minha voz de robô"],"hi":["मेरी आवाज़ रोबोट जैसी बनाओ"],"ja":["声をロボットみたいにして"],"zh":["把我的声音变成机器人"]}),
"scam": ("shield|+scamCheck|+cleanLinks", ["is this text message a scam","check if this link is safe","someone sent me a strange link"],
  {"es":["¿este mensaje es una estafa?"],"fr":["ce message est-il une arnaque ?"],"de":["ist diese Nachricht Betrug?"],"it":["questo messaggio è una truffa?"],"pt":["essa mensagem é golpe?"],"hi":["क्या यह मैसेज धोखा है"],"ja":["このメッセージは詐欺？"],"zh":["这条短信是诈骗吗"]}),
"qr": ("qrwifi|+makeQr|+wifiQr|+readCode", ["make a qr code for my wifi","scan this qr code"],
  {"es":["hacer un código qr para mi wifi"],"fr":["créer un code qr pour mon wifi"],"de":["einen QR-Code für mein WLAN machen"],"it":["creare un codice qr per il mio wifi"],"pt":["criar um código qr para meu wifi"],"hi":["मेरे वाईफाई का क्यूआर कोड बनाओ"],"ja":["WiFiのQRコードを作って"],"zh":["给我的wifi做二维码"]}),
"bill": ("billsplit", ["split the bill between four friends","who owes what for dinner"],
  {"es":["dividir la cuenta entre cuatro"],"fr":["partager l'addition entre quatre"],"de":["die Rechnung durch vier teilen"],"it":["dividere il conto in quattro"],"pt":["dividir a conta entre quatro"],"hi":["बिल चार लोगों में बाँटो"],"ja":["4人で割り勘して"],"zh":["四个人分摊账单"]}),
"receipt": ("warranty|datagrab|+expenseRow|+pullReceipt|+makeTable", ["turn my receipts into an expense spreadsheet","add this receipt to my expenses"],
  {"es":["pasar mis recibos a una hoja de gastos"],"fr":["mettre mes reçus dans un tableau de dépenses"],"de":["meine Quittungen in eine Ausgabentabelle bringen"],"it":["mettere le mie ricevute in un foglio spese"],"pt":["colocar meus recibos numa planilha de despesas"],"hi":["मेरी रसीदें खर्च की शीट में डालो"],"ja":["レシートを経費表にまとめて"],"zh":["把收据整理成报销表"]}),
"table": ("datagrab|+makeTable", ["copy this printed table into excel","photo of a table to a spreadsheet"],
  {"es":["pasar esta tabla a excel"],"fr":["copier ce tableau dans excel"],"de":["diese Tabelle in Excel übertragen"],"it":["copiare questa tabella in excel"],"pt":["passar esta tabela para o excel"],"hi":["इस टेबल को एक्सेल में डालो"],"ja":["この表をエクセルにして"],"zh":["把这个表格转成excel"]}),
"card": ("cards|+businessCard", ["save this business card to my contacts","scan a visiting card"],
  {"es":["guardar esta tarjeta de visita en contactos"],"fr":["enregistrer cette carte de visite dans mes contacts"],"de":["diese Visitenkarte in meine Kontakte speichern"],"it":["salvare questo biglietto da visita nei contatti"],"pt":["salvar este cartão de visita nos contatos"],"hi":["यह विज़िटिंग कार्ड कॉन्टैक्ट में सेव करो"],"ja":["この名刺を連絡先に保存して"],"zh":["把这张名片存到通讯录"]}),
"clean": ("cleaner|reclaim", ["my storage is full","find duplicate photos","delete old screenshots"],
  {"es":["mi almacenamiento está lleno"],"fr":["mon stockage est plein"],"de":["mein Speicher ist voll"],"it":["la mia memoria è piena"],"pt":["meu armazenamento está cheio"],"hi":["मेरा स्टोरेज भर गया है"],"ja":["ストレージがいっぱい"],"zh":["我的存储空间满了"]}),
"stitch": ("stitch", ["join my chat screenshots into one long picture","stitch screenshots together"],
  {"es":["unir capturas de pantalla en una imagen larga"],"fr":["assembler des captures d'écran en une longue image"],"de":["Screenshots zu einem langen Bild zusammenfügen"],"it":["unire gli screenshot in un'immagine lunga"],"pt":["juntar capturas de tela numa imagem longa"],"hi":["स्क्रीनशॉट जोड़कर एक लंबी तस्वीर बनाओ"],"ja":["スクショを1枚の長い画像につなげて"],"zh":["把截图拼成一张长图"]}),
"slideshow": ("animate|beatreel|trailer", ["make a slideshow from my photos with music","turn photos into a video"],
  {"es":["hacer un vídeo con mis fotos y música"],"fr":["faire un diaporama de mes photos en musique"],"de":["eine Diashow aus meinen Fotos mit Musik machen"],"it":["fare uno slideshow con le mie foto e musica"],"pt":["fazer um vídeo com minhas fotos e música"],"hi":["मेरी फोटो से म्यूज़िक वाला वीडियो बनाओ"],"ja":["写真で音楽付きのスライドショーを作って"],"zh":["用我的照片做带音乐的幻灯片"]}),
"identify": ("identify|+identify", ["what plant is this","what breed is this dog"],
  {"es":["¿qué planta es esta?"],"fr":["quelle est cette plante ?"],"de":["was ist das für eine Pflanze?"],"it":["che pianta è questa?"],"pt":["que planta é essa?"],"hi":["यह कौन सा पौधा है"],"ja":["この植物は何？"],"zh":["这是什么植物"]}),
"park": ("gpsdash", ["remember where I parked","find my car"],
  {"es":["recordar dónde aparqué"],"fr":["me rappeler où je me suis garé"],"de":["merken, wo ich geparkt habe"],"it":["ricordare dove ho parcheggiato"],"pt":["lembrar onde estacionei"],"hi":["याद रखो मैंने गाड़ी कहाँ पार्क की"],"ja":["駐車した場所を覚えて"],"zh":["记住我停车的位置"]}),
"torch": ("light", ["turn on the torch","flashlight please"],
  {"es":["encender la linterna"],"fr":["allumer la lampe torche"],"de":["die Taschenlampe einschalten"],"it":["accendere la torcia"],"pt":["ligar a lanterna"],"hi":["टॉर्च जलाओ"],"ja":["ライトをつけて"],"zh":["打开手电筒"]}),
"price": ("pricecheck|+priceCompare", ["which pack is cheaper per ounce","compare these two prices"],
  {"es":["¿qué paquete sale más barato?"],"fr":["quel paquet est le moins cher ?"],"de":["welche Packung ist günstiger?"],"it":["quale confezione costa meno?"],"pt":["qual pacote é mais barato?"],"hi":["कौन सा पैक सस्ता है"],"ja":["どっちのパックが安い？"],"zh":["哪一包更便宜"]}),
"zip": ("zipmaker", ["zip these files together","send lots of photos as one file"],
  {"es":["comprimir estos archivos en un zip"],"fr":["mettre ces fichiers dans un zip"],"de":["diese Dateien in eine ZIP packen"],"it":["mettere questi file in uno zip"],"pt":["colocar estes arquivos num zip"],"hi":["इन फाइलों का ज़िप बनाओ"],"ja":["これらのファイルをZIPにして"],"zh":["把这些文件打包成zip"]}),
"vault": ("vault", ["hide my private photos","lock away photos my kids can't see"],
  {"es":["ocultar mis fotos privadas"],"fr":["cacher mes photos privées"],"de":["meine privaten Fotos verstecken"],"it":["nascondere le mie foto private"],"pt":["esconder minhas fotos privadas"],"hi":["मेरी निजी फोटो छिपाओ"],"ja":["プライベートな写真を隠して"],"zh":["隐藏我的私密照片"]}),
"form": ("pdfform", ["fill in this pdf form","type my name into a form"],
  {"es":["rellenar este formulario pdf"],"fr":["remplir ce formulaire pdf"],"de":["dieses PDF-Formular ausfüllen"],"it":["compilare questo modulo pdf"],"pt":["preencher este formulário pdf"],"hi":["यह पीडीएफ फॉर्म भरो"],"ja":["このPDFフォームに記入して"],"zh":["填写这个pdf表格"]}),
"redact": ("pdfredact|scrub|+hideSensitive", ["black out my bank details in this pdf","redact my address from a document"],
  {"es":["tachar mis datos bancarios del pdf"],"fr":["masquer mes coordonnées bancaires dans le pdf"],"de":["meine Bankdaten im PDF schwärzen"],"it":["oscurare i miei dati bancari nel pdf"],"pt":["ocultar meus dados bancários no pdf"],"hi":["पीडीएफ में मेरी बैंक डिटेल छिपाओ"],"ja":["PDFの口座情報を黒塗りして"],"zh":["把pdf里的银行信息涂黑"]}),
"fixtext": ("textstudio|+rewrite|+cleanText", ["fix my spelling and grammar","make this message more polite","reply to this email"],
  {"es":["corregir la ortografía de mi texto"],"fr":["corriger l'orthographe de mon texte"],"de":["die Rechtschreibung meines Textes korrigieren"],"it":["correggere l'ortografia del mio testo"],"pt":["corrigir a ortografia do meu texto"],"hi":["मेरे टेक्स्ट की गलतियाँ ठीक करो"],"ja":["文章のスペルを直して"],"zh":["修改我文字里的错别字"]}),
"decide": ("thinking", ["help me decide between two job offers","pros and cons of moving"],
  {"es":["ayúdame a decidir entre dos opciones"],"fr":["aide-moi à choisir entre deux options"],"de":["hilf mir, mich zwischen zwei Optionen zu entscheiden"],"it":["aiutami a scegliere tra due opzioni"],"pt":["me ajude a decidir entre duas opções"],"hi":["दो विकल्पों में चुनने में मदद करो"],"ja":["二つの選択肢で迷ってる"],"zh":["帮我在两个选择之间做决定"]}),
"measure": ("measure", ["measure this room","how long is this table"],
  {"es":["medir esta habitación"],"fr":["mesurer cette pièce"],"de":["diesen Raum ausmessen"],"it":["misurare questa stanza"],"pt":["medir este quarto"],"hi":["यह कमरा नापो"],"ja":["この部屋を測って"],"zh":["测量这个房间"]}),
}
STYLES = {
 "terse": lambda p: p,
 "polite": lambda p: "Could you please " + p + "?" if not p.endswith("?") else "Please tell me, " + p,
 "rambling": lambda p: "so I've been meaning to sort this out for ages and I'm not very good with phones, but basically I want to " + p + ", if that makes sense",
 "spoken": lambda p: "um hey tenzy, " + p + " please",
}
def typo(p):
    w=p.split(); i=max(range(len(w)), key=lambda k: len(w[k])); x=w[i]
    if len(x)>4: x=x[0]+x[2]+x[1]+x[3:]
    w[i]=x; return " ".join(w)
# custom tools: (saved name, request, flow id)
CUSTOM = [("Receipt to sheet","run my receipt to sheet tool"),("Night photo fix","use night photo fix on this"),("Wedding reel","open my wedding reel"),
 ("Invoice signer","sign with invoice signer"),("Quiet video","make it a quiet video with my tool"),("Menu reader","menu reader please"),
 ("Kids faces hider","kids faces hider on these photos"),("School form filler","run school form filler"),("Podcast cleanup","podcast cleanup on this recording"),
 ("Tiny PDF","make a tiny pdf with my tiny pdf tool"),("Gym log","add to my gym log"),("Trip slideshow","run trip slideshow"),
 ("Price compare pack","price compare pack"),("Scan to Drive","scan to drive"),("Voice memo notes","use voice memo notes"),
 ("Sticker maker for mum","sticker maker for mum"),("WhatsApp shrinker","whatsapp shrinker on this video"),("Dark photo booster","dark photo booster"),
 ("Expense row","expense row from this"),("Bill buddy","bill buddy")]
def cases():
    out=[]
    for k,(want,en,other) in I.items():
        for p in en:
            for s,f in STYLES.items(): out.append((s,"en",f(p),want))
        out.append(("typo","en",typo(en[0]),want))
        for l,ps in other.items():
            for p in ps: out.append(("terse",l,p,want))
            out.append(("polite",l,{"es":"por favor, ","fr":"s'il te plaît, ","de":"bitte ","it":"per favore, ","pt":"por favor, ","hi":"कृपया ","ja":"お願い、","zh":"请"}[l]+ps[0],want))
    for name,req in CUSTOM: out.append(("custom","en",req,"@"+name))
    return out
import hashlib
def held(r): return int(hashlib.md5(r.encode()).hexdigest(),16)%10<3
if __name__=="__main__":
    import sys
    c=cases(); print(len(c),file=sys.stderr)
    with open(sys.argv[1],"w",encoding="utf-8") as f:
        for s,l,r,w in c: f.write(f"{s}\t{l}\t{'held' if held(r) else 'open'}\t{r}\t{w}\n")
