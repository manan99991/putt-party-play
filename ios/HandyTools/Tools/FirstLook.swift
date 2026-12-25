import SwiftUI

/// What a tool does and what it can't, in two plain lines: open the first time the tool is opened, one closed row after
/// that (20 Dec, Manan: "one-time, very simple: what the tool CAN and CANNOT do"). For the tools without their own
/// step-by-step "How to use"; shown by every tool page in the same place.
enum ToolGuide {
    struct Lines: Equatable { let can: String, cannot: String }
    static let all: [String: Lines] = [
        "studio": .init(can: "Pick a photo and choose a job: fix it, cut it out, resize it or make a passport photo.", cannot: "It can't bring back detail that was never in the photo."),
        "cards": .init(can: "Photograph cards, or pick up to 30. Check each one, then save it to Contacts.", cannot: "Fancy lettering can be misread, so look before you save."),
        "pdfannotate": .init(can: "Open a PDF, then mark words, draw, point or write on it.", cannot: "It can't change the words already printed there."),
        "pdfsign": .init(can: "Draw your signature once, then put it on any PDF.", cannot: "It isn't a certified digital signature, which some offices ask for."),
        "pdfprotect": .init(can: "Add a password or a watermark to a PDF, or take a password off.", cannot: "It can't open a PDF if you don't know its password."),
        "pdfsearchable": .init(can: "Makes the words in a scanned PDF searchable and copyable. The pages stay as they are.", cannot: "Very faint or handwritten words may be missed."),
        "pdfform": .init(can: "Tap a box in a PDF form and type.", cannot: "It can't send the form in for you."),
        "pdfredact": .init(can: "Type a name or draw a box, and it is taken out of the PDF for good.", cannot: "It can't be undone in the new copy. Your original stays as it was."),
        "zipmaker": .init(can: "Puts many photos and files into one file to send.", cannot: "Photos and videos hardly get smaller by zipping alone."),
        "celebrate": .init(can: "Pick a video or photo, then add places, faces, music and looks. You see it before you save.", cannot: "Long videos take a while to save. You can leave, and Tenzy tells you when it's done."),
        "post": .init(can: "Makes one video the right shape and size for each app you post to.", cannot: "The last tap to post is always yours, in that app."),
        "funny": .init(can: "Pick a video, choose the moment, and add a record scratch, a zoom or crickets.", cannot: "It works on one moment at a time."),
        "beatreel": .init(can: "Pick clips and photos. They're cut to the beat of Tenzy's own music.", cannot: "It can't use streamed songs."),
        "trailer": .init(can: "Pick a few clips and get a film trailer with a narrator and titles.", cannot: "One short clip isn't much of a trailer. Pick several."),
        "animate": .init(can: "Pick photos and choose a style. The preview plays before you save.", cannot: "It moves your photos; it doesn't make the people in them move."),
        "collage": .init(can: "Pick up to 12 photos. Tap one to make it the big one.", cannot: "It makes a picture, not a video. Animate does videos."),
        "faceemoji": .init(can: "Every face is covered when the photo opens. Tap a face to show it again.", cannot: "A face turned right away may be missed, so check before you share."),
        "meme": .init(can: "Pick a photo and choose a caption, or type your own.", cannot: "Jokes are written on your phone, so some land better than others."),
        "scenes": .init(can: "Pick a photo of someone and put them in a funny scene.", cannot: "Drawn scenes need a newer iPhone with Apple Intelligence."),
        "comicstrip": .init(can: "Pick one to four photos. They become a comic, and you fill in the bubbles.", cannot: "Without Apple Intelligence you get inked photos, not drawn characters."),
        "sticker": .init(can: "Pick a photo. The person, pet or thing is cut out and made a sticker.", cannot: "A busy or blurry background can leave rough edges."),
        "audiocompress": .init(can: "Makes a recording small enough to email or message.", cannot: "Very small sizes sound rougher. Listen before you send."),
        "ringtone": .init(can: "Choose up to 30 seconds of a song or video you own.", cannot: "Apple Music songs are locked and can't be used."),
        "audioedit": .init(can: "Keep the part you want, fade it, and cut long silences.", cannot: "It can't remove one voice from a mix."),
        "audiomix": .init(can: "Join recordings or videos in order, or change their speed.", cannot: "It plays them one after another, not on top of each other."),
        "audiotags": .init(can: "Finds a song's name and cover, or names a recording from what's said.", cannot: "Songs that are new or rare may not be found."),
        "audioclean": .init(can: "Takes out hum and hiss and evens the volume. Compare before and after.", cannot: "It can't remove another person talking."),
        "soundboard": .init(can: "Record or pick a voice, then choose how it sounds.", cannot: "It can't copy a real person's voice."),
        "menu": .init(can: "Photograph a menu and read it in your language, dish by dish.", cannot: "Allergy hints are only hints. Always ask the staff."),
        "planner": .init(can: "Photograph a list or whiteboard and tick things off here.", cannot: "Messy handwriting may need a quick fix."),
        "untangle": .init(can: "Type everything on your mind and get a timed plan for the day.", cannot: "It doesn't read your calendar, so type in anything with a fixed time."),
        "medreminder": .init(can: "Add a medicine and get an alert at each dose, with a Taken button.", cannot: "It doesn't give medical advice. Check with your doctor or pharmacist."),
        "daydiary": .init(can: "Tap Good or Bad once a day, and add a voice note if you like.", cannot: "Looking back needs your PIN or Face ID. Nobody else can read it."),
        "measure": .init(can: "Point the camera and tap two spots to measure between them.", cannot: "It's close, not exact. Use a tape before you cut anything."),
        "seeread": .init(can: "Magnify small print, hear it read aloud, or have a scene described.", cannot: "Don't rely on it for medicine doses or for crossing a road."),
    ]
}

struct FirstLook: View {
    let id: String
    let lines: ToolGuide.Lines
    @State private var open: Bool
    init(id: String, lines: ToolGuide.Lines) {
        self.id = id; self.lines = lines
        _open = State(initialValue: !UserDefaults.standard.bool(forKey: "firstlook.seen.\(id)"))
    }
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Button { withAnimation(.easeInOut(duration: 0.2)) { open.toggle() } } label: {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "lightbulb.fill").font(.nunito(size: 13)).foregroundStyle(HandyColor.accent)
                    Text(L("What it does")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Spacer()
                    Image(systemName: open ? "chevron.up" : "chevron.down").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
                }.frame(minHeight: 44).contentShape(Rectangle())
            }.buttonStyle(.plain).padding(.vertical, -11).accessibilityIdentifier("first-look")
            if open {
                row("checkmark.circle.fill", HandyColor.success, lines.can)
                row("info.circle.fill", HandyColor.amber, lines.cannot)
            }
        }
        .padding(HandySpacing.s12).frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.accentSoft.opacity(0.6), in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .onAppear { UserDefaults.standard.set(true, forKey: "firstlook.seen.\(id)") }
    }
    private func row(_ icon: String, _ tint: Color, _ line: String) -> some View {
        HStack(alignment: .top, spacing: HandySpacing.s8) {
            Image(systemName: icon).font(.nunito(size: 14)).foregroundStyle(tint).accessibilityHidden(true)
            Text(L(line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
    }
}
