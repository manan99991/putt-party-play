import Foundation
@testable import HandyTools

/// Real-sounding requests for "Describe it", one a line: what was said | the steps the tool must contain | how it ends.
/// Steps may be in any order and others are allowed; "a/b" accepts either. "CANNOT" is a request no step can meet: the
/// answer must say so, or build nothing — never hand over a tool as if it did the job.
///
/// Two sets, both written on 21 Dec before the planner was changed for them. `working` is what the planner is improved
/// against, and its misses are printed. `heldOut` is only ever scored: its misses are NOT printed, and nobody should read
/// them to write a rule. If a held-out line has to be looked into, move it to `working` and write a new one.
enum PlannerRequests {
    struct Case { let ask: String; let needs: [[Block]]; let ends: ChainFinish.Kind?; let cannot: Bool }

    static func parse(_ s: String) -> [Case] {
        s.split(separator: "\n").compactMap { line in
            let p = line.split(separator: "|", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
            guard p.count >= 2, !p[0].isEmpty else { return nil }
            if p[1] == "CANNOT" { return Case(ask: p[0], needs: [], ends: nil, cannot: true) }
            let needs = p[1].split(separator: ",").map { $0.split(separator: "/").map { b -> Block in
                guard let x = Block(rawValue: b.trimmingCharacters(in: .whitespaces)) else { fatalError("no such step: \(b) in \(line)") }
                return x
            } }
            return Case(ask: p[0], needs: needs, ends: p.count > 2 ? ChainFinish.Kind(rawValue: p[2]) : nil, cannot: false)
        }
    }

    static let heldOut = parse("""
    shrink these holiday snaps so they go through on email | shrinkImage | mail
    i keep getting told my upload is too big can you get my photo below 500 kb | shrinkImage
    lose the backgroud behind my shoes for a listing | cutout
    my picture came out really dark can you fix that | enhance
    i need jpgs not heics | convertImage
    cover up the kids faces before i post it | hideSensitive/emojiFaces
    get rid of where the photo was taken | stripLocation
    visa photo for the uk | passportPhoto
    write DO NOT COPY across a photo of my licence | watermark
    make it exactly 1080 by 1350 pixels | resizePhoto
    make a whatsapp sticker of my dog | sticker
    turn my selfie into a cartoon | artFilter
    funny caption on top of this picture like a meme | meme
    what is this bug i found in the garden | identify
    tell me whats in this photo my eyesight is bad | describe
    type out what this letter says | readText
    whats the wording on this sign | readText
    take a picture of the recipe and give me the text | readText
    photograph three pages and get one pdf | photoPdf
    scan my contract and email it as a pdf | photoPdf | mail
    sign this form with my signature | stamp
    take the details off this visiting card and save the person | businessCard
    put this concert poster in my calendar | calendarEvent
    school newsletter photo into calendar dates | calendarEvent
    whiteboard from todays meeting into action items | actionItems
    log my fuel receipts into one expense sheet | expenseRow
    snap a receipt and have it added to my running expenses list | expenseRow
    what did i spend according to this receipt | pullReceipt
    when is the last day i can take this back to the shop from the receipt | returnBy
    which cereal is cheaper per 100g from this shelf photo | priceCompare
    photo of a table into excel | makeTable
    read the barcode on this box | readCode
    is this qr code safe to open | readCode
    make a qr of our guest wifi | wifiQr
    make a qr code from this link | makeQr
    qr code with my phone number and name on it | contactQr
    clean up the weird line breaks in this text i copied | cleanText
    give me the gist of this long message | summarize
    boil this down to two sentences | summarize
    make this sound friendlier | rewrite
    reword this complaint so its firm but polite | rewrite
    put this in german | translate
    what does this french label say in english | readText,translate
    somebody texted me about a parcel is it dodgy | scamCheck
    strip the utm stuff out of this url | cleanLinks
    pull every email address out of this text | pullDetails
    message this number on whatsapp without adding them | chatLink
    read my essay back to me | readAloud
    turn this blog post into something i can listen to while driving | readAloud
    keep this article as a pdf for later | pageText,textPdf
    three line summary of this website | pageText,summarize
    make a pdf out of what i typed | textPdf
    write down what they said in the voicemail | speechText
    transcribe my interview and pull out the main points | speechText,summarize
    voice note to todo list | speechText,actionItems
    make me sound like a robot | voiceChange
    give my recording a deep scary voice | voiceChange
    video is 300 mb get it under 25 | videoShrink
    clip too big for whatsapp | videoShrink
    pull a photo out of this video | videoStill
    kill the audio on this clip | videoMute
    just want the sound from this video | videoAudio
    only keep the first ten seconds of the video | videoTrim
    chop the last 5 seconds clip out as its own video | videoTrim
    make a looping gif from my video | videoGif
    my video is upside down | videoRotate
    make this landscape video tall for stories | videoVertical/postTo
    put subtitles on my clip | videoCaptions
    slow motion please on this video | videoSpeed
    play my video backwards | videoLoop
    get this clip ready for tik tok | postTo
    birthday video with confetti | videoCelebrate
    my pdf is too large to upload make it under 2mb | pdfShrink
    password protect my bank statement pdf | pdfLock
    take pages 2 to 4 out of this pdf | pdfPages
    join these pdfs together | pdfPages
    what are the key points in this pdf | pdfText,summarize
    copy the words from a pdf | pdfText
    read this pdf aloud | pdfText,readAloud
    spanish pdf into english | pdfText,translate
    ok so what i want is i take a photo of my kids drawing and it makes the colours nicer and then sends it to grandma by email | enhance | mail
    um can it like take the receipt and get the total and then text it to my wife | pullReceipt | message
    you know those long voice messages people send i want just the short version | speechText,summarize
    i take a pic of a menu in japanese and it says it out loud in english | readText,translate,readAloud
    hide the card number in this screenshot then make it smaller | hideSensitive,shrinkImage
    take off the location put my name as a watermark saying jo smith and make it a jpg | stripLocation,watermark,convertImage
    remve bakground of pictre | cutout
    tarnscribe this recordng | speechText
    comprss vidio | videoShrink
    sumarise ths artical | pageText/summarize
    transalte the sign to inglish | translate
    quita la ubicación de mis fotos | stripLocation
    haz el vídeo más pequeño y envíalo por correo | videoShrink | mail
    traduce este menú al inglés | translate
    résume ce texte en trois phrases | summarize
    transforme mes photos en pdf | photoPdf
    transkribiere diese sprachnachricht | speechText
    hintergrund aus dem foto entfernen | cutout
    trascrivi questa registrazione | speechText
    comprimi questo video | videoShrink
    remova o fundo desta foto | cutout
    coloque uma senha neste pdf | pdfLock
    इस फोटो का बैकग्राउंड हटाओ | cutout
    इस वीडियो को छोटा करो | videoShrink
    写真の背景を消して | cutout
    この動画を小さくして | videoShrink
    把这张照片转成pdf | photoPdf
    翻译这段文字成英文 | translate
    book me a taxi to the airport | CANNOT
    order a pizza | CANNOT
    remove my ex from this photo | CANNOT
    make the person in the photo smile | CANNOT
    add a song to my video | CANNOT
    upload this to google drive | CANNOT
    pay my electricity bill | CANNOT
    crop the sky out of this picture | CANNOT
    print this document | CANNOT
    turn my photo into a 3d model | CANNOT
    """)

    static let working = parse("""
    my photo is 8 megabytes get it down to 1 | shrinkImage
    reduce picture size for a job application site | shrinkImage
    make all my photos small and send them to my sister by text | shrinkImage | message
    photo has to be less than 200kb for the portal | shrinkImage
    pictures without gps please | stripLocation
    delete the location info from my image | stripLocation
    white background behind this product | cutout
    get my cat out of the background | cutout
    isolate the person in this photo | cutout
    this photo is blurry and dull improve it | enhance
    brighten my picture | enhance
    fix the colors in my photo | enhance
    save heic as jpeg | convertImage
    i want this image as png | convertImage
    blur number plates | hideSensitive
    black out the account number in this screenshot | hideSensitive
    pixelate faces in my photo and send on whatsapp | hideSensitive | message
    indian passport photo | passportPhoto
    2x2 inch photo for us visa | passportPhoto
    driving licence photo with watermark that says only for hotel check in | watermark
    put copyright my name on my pictures | watermark
    scale the image to 1920x1080 | resizePhoto
    i need this 300 by 300 | resizePhoto
    sticker from this photo | sticker
    put a smiley over my sons face | emojiFaces
    make this pic a mosaic of emojis | emojiMosaic
    black and white version of this photo | artFilter
    pop art portrait of my girlfriend | artFilter
    meme with top text when monday comes | meme
    name this flower | identify
    which mushroom is this | identify
    is this a poisonous plant | identify
    explain this picture to me | describe
    describe the photo for a blind person | describe
    extract text from image | readText
    ocr this | readText
    copy the serial number off this label | readText
    what does this handwriting say | readText
    turn my handwritten notes into typed text | readText
    scan document to pdf | photoPdf
    make one pdf from these photos of homework | photoPdf
    scan the lease make a pdf and email it to the landlord | photoPdf | mail
    pdf of my id under 1mb | photoPdf,pdfShrink
    add my signature and todays date | stamp
    stamp paid on this invoice | stamp
    save this business card | businessCard
    turn this email signature into a contact | businessCard
    add the person on this card to my phone | businessCard
    wedding invite to calendar | calendarEvent
    put this appointment letter in my calendar | calendarEvent
    make a calendar event from this text | calendarEvent
    make a list of things to do from this photo | actionItems
    find the tasks in this email | actionItems
    what do i need to do from these notes | actionItems
    turn this shopping list photo into a checklist | actionItems
    expenses from my receipts into a csv every friday | expenseRow
    receipt to expense sheet and email to bookkeeper | expenseRow | mail
    add this lunch receipt to my work expenses | expenseRow
    how much was the tax on this receipt | pullReceipt
    get store date and total from receipt | pullReceipt
    return deadline from this receipt | returnBy
    remind me before the return window closes on this purchase receipt | returnBy
    compare the prices per kilo in this photo | priceCompare
    best value for money on this shelf | priceCompare
    convert this printed table to a spreadsheet | makeTable
    text to csv | makeTable
    what does this barcode say | readCode
    scan this qr and check if its a scam | readCode,scamCheck
    qr code for my wifi password | wifiQr
    turn this text into a qr code | makeQr
    qr code for my instagram link | makeQr
    share my number as a qr | contactQr
    remove duplicate lines from my list | cleanText
    this text has extra spaces everywhere fix it | cleanText
    shorten this text | summarize
    tldr of this message | summarize
    key points from these notes | summarize
    one sentence version please of this paragraph | summarize
    make my email sound professional | rewrite
    rephrase this in simple words | rewrite
    shorter and friendlier version of my message | rewrite
    fix my grammar | rewrite
    how do you say this in italian | translate
    translate my message to hindi | translate
    translate this photo of a letter from german to english | readText,translate
    what does this menu say in english | readText,translate
    is this link safe | scamCheck/cleanLinks
    did my bank really send this message | scamCheck
    check this text for fraud | scamCheck
    clean this amazon link | cleanLinks
    get the phone numbers from this text | pullDetails
    list all links in this message | pullDetails
    whatsapp a number thats not in my contacts | chatLink
    say this text out loud | readAloud
    make an audio version of my notes | readAloud
    read me the words in this photo | readText,readAloud
    web page to audio | pageText,readAloud
    read this article to me | pageText,readAloud
    download this webpage as pdf | pageText,textPdf
    summarise the article at this link | pageText,summarize
    turn this text into a pdf document | textPdf
    save my notes as pdf and email them | textPdf | mail
    speech to text for my audio file | speechText
    what is she saying in this voice message | speechText
    write out this podcast | speechText
    minutes of the meeting from the recording | speechText,summarize
    lecture audio into bullet points | speechText,summarize
    translate this voice message into english | speechText,translate
    transcribe my voice memo and email it to me | speechText | mail
    tasks from my voice memo | speechText,actionItems
    old radio voice for my recording | voiceChange
    change my voice to a monster | voiceChange
    compress this video | videoShrink
    make my movie file smaller | videoShrink
    video under 16 mb for whatsapp | videoShrink
    get a picture from a video | videoStill
    thumbnail from my video | videoStill
    remove audio from video | videoMute
    silent version of this clip | videoMute
    video to mp3 | videoAudio
    extract the music from this video | videoAudio
    trim video to 15 seconds | videoTrim
    keep the last 20 seconds of my clip | videoTrim
    first minute of this video only | videoTrim
    gif from video | videoGif
    turn my live photo into a gif | videoGif
    video is sideways fix it | videoRotate
    flip my video its the wrong way up | videoRotate
    9:16 version of my video | videoVertical
    crop video for reels | videoVertical/postTo
    subtitles for deaf viewers on this video | videoCaptions
    captions on my video and make it vertical | videoCaptions,videoVertical
    make the video twice as fast | videoSpeed
    timelapse from my video | videoSpeed
    slow mo my golf swing video | videoSpeed
    reverse this clip | videoLoop
    boomerang | videoLoop
    make this ready for youtube shorts | postTo
    share my clip to snapchat | postTo
    diwali greeting on my video | videoCelebrate
    christmas snow on this video | videoCelebrate
    mute the video and make it smaller | videoMute,videoShrink
    trim the clip to 10 seconds and turn it into a gif | videoTrim,videoGif
    take the sound out of the video and write what is said | videoAudio,speechText
    pdf smaller than 1 mb | pdfShrink
    compress pdf and email | pdfShrink | mail
    encrypt this pdf | pdfLock
    stop people copying my pdf | pdfLock
    mark this pdf confidential | pdfLock
    remove all but the first page of the pdf | pdfPages
    merge two pdfs | pdfPages
    split pdf pages 3-5 | pdfPages
    pdf to text | pdfText
    extract words from this pdf and sum them up | pdfText,summarize
    listen to a pdf | pdfText,readAloud
    translate a pdf into french | pdfText,translate
    pdf tasks into a to do list | pdfText,actionItems
    ok so i have like a hundred photos from the wedding and theyre huge i just want them smaller and without the location so i can send them round | stripLocation,shrinkImage
    basically every time i get a receipt i want to snap it and have it go in the expenses thing and then at the end email it to my boss | expenseRow | mail
    can you make something that listens to my voice memo and turns it into a nice polite email | speechText,rewrite | mail
    take a photo of the noticeboard get the words out translate to polish and read it to me | readText,translate,readAloud
    so my mum doesnt read english i want to photograph letters and have them in hindi | readText,translate
    blur the faces take out the location and make it a pdf | hideSensitive,stripLocation,photoPdf
    i need the background gone and then 1000 by 1000 for ebay | cutout,resizePhoto
    crop nothing just watermark my photo saying sample and shrink it to 1 mb | watermark,shrinkImage
    read the text in this screenshot summarise it and text it to my brother | readText,summarize | message
    get the audio from my video transcribe it and summarise | videoAudio,speechText,summarize
    remove tracking from the link and make a qr code of it | cleanLinks,makeQr
    webpage in spanish give me a summary in english | pageText,summarize,translate
    make my photo brighter then black and white | enhance,artFilter
    receipt photo to pdf | photoPdf
    shrnk my foto | shrinkImage
    convrt heic too jpg | convertImage
    remov locaton from pics | stripLocation
    traslate to spansh | translate
    pasport foto | passportPhoto
    mak a stikcer | sticker
    summry of pdf | pdfText,summarize
    captoins on my vidoe | videoCaptions
    reciept to spredsheet | expenseRow
    qr cod for wifi | wifiQr
    haz la foto más pequeña | shrinkImage
    quita el fondo de esta foto | cutout
    traduce este texto al inglés | translate
    transcribe esta nota de voz | speechText
    convierte el vídeo en gif | videoGif
    pon una contraseña a este pdf | pdfLock
    réduis la taille de cette photo | shrinkImage
    supprime l'arrière-plan de la photo | cutout
    traduis ce document en anglais | translate
    transcris ce message vocal | speechText
    mets un mot de passe sur ce pdf | pdfLock
    mach das foto kleiner | shrinkImage
    foto in pdf umwandeln | photoPdf
    übersetze diesen text ins englische | translate
    video verkleinern und per e-mail senden | videoShrink | mail
    fasse diesen text zusammen | summarize
    rimpicciolisci questa foto | shrinkImage
    togli lo sfondo dalla foto | cutout
    traduci questo testo in inglese | translate
    riassumi questo pdf | pdfText,summarize
    diminua esta foto | shrinkImage
    transcreva este áudio | speechText
    traduza este texto para inglês | translate
    transforme o vídeo em gif | videoGif
    इस फोटो को छोटा करो | shrinkImage
    इस रसीद को खर्च में जोड़ो | expenseRow
    इसे अंग्रेज़ी में अनुवाद करो | translate
    फोटो से पीडीएफ बनाओ | photoPdf
    写真を小さくして | shrinkImage
    この文章を英語に翻訳して | translate
    動画をgifにして | videoGif
    録音を文字起こしして | speechText
    把照片变小 | shrinkImage
    去掉照片背景 | cutout
    把录音转成文字 | speechText
    总结这篇文章 | summarize
    call my dentist | CANNOT
    add background music to this video | CANNOT
    merge these two videos | CANNOT
    remove the man in the background from my photo | CANNOT
    swap our faces | CANNOT
    make me look younger | CANNOT
    fill in this form for me | CANNOT
    print my photos | CANNOT
    save it to dropbox | CANNOT
    automatically post to instagram every day | CANNOT
    what is the weather tomorrow | CANNOT
    play some music | CANNOT
    turn off the lights | CANNOT
    write me a novel | CANNOT
    book a table for two | CANNOT
    find me a cheap flight | CANNOT
    track my package | CANNOT
    invest my money | CANNOT
    """)
}
