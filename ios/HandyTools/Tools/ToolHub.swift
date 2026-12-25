import SwiftUI

/// One home for jobs that belong together (Notes from Speech, Audio Editor). Each job is a big, clearly named
/// card — what it's for, what you get — and opens the full tool it always was, so nothing is lost by bringing
/// them together. Back returns here.
struct ToolHub: View {
    let id: String

    struct Job: Identifiable { let id: String; let title: String; let line: String; let gets: String }

    static func jobs(_ hub: String) -> [Job] {
        switch hub {
        case "speechnotes": return [
            Job(id: "voicenotes", title: "Talk and take notes", line: "Speak and watch the words appear. When you stop, you get a summary and the to-dos.", gets: "Notes kept with their sound, searchable and shareable"),
            Job(id: "meetingnotes", title: "Notes from a meeting recording", line: "Pick a recording or a video of a meeting.", gets: "A summary, a to-do list, a ready follow-up email, and every word to search and hear"),
        ]
        case "audiostudio": return [
            Job(id: "audioedit", title: "Trim and fade", line: "Keep just the part you want, fade it in and out, cut long silences.", gets: "A clean M4A or WAV you can hear before saving"),
            Job(id: "ringtone", title: "Make a ringtone", line: "Choose up to 30 seconds of any song or video.", gets: "A ringtone file, with the steps to set it"),
            Job(id: "audiomix", title: "Join clips or change speed", line: "Put recordings in order as one file, or play a lecture faster or slower without the chipmunk effect.", gets: "One file, played back before you save"),
            Job(id: "audioclean", title: "Make it clearer", line: "Remove hum and hiss, and bring a quiet recording up to an even volume.", gets: "A clearer recording, before and after to compare"),
        ]
        case "scan": return [Job(id: "pdfsearchable", title: "Make a PDF searchable", line: "Already have a scanned PDF? Read every page so you can search, select and copy its words.", gets: "A searchable PDF, with the text shown before you save")]
        case "fitit": return [
            Job(id: "shrinkphotos", title: "Shrink lots of photos", line: "Make many photos smaller at once, same picture.", gets: "Smaller copies, sizes shown before you save"),
            Job(id: "shrinkvideos", title: "Shrink big videos", line: "Free space or send a long video, same picture.", gets: "A smaller video, played back before you save"),
            Job(id: "audiocompress", title: "Shrink a recording", line: "Make a voice memo or song small enough to email or message.", gets: "A smaller audio file, sizes shown before you choose")]
        case "celebrate": return [Job(id: "funny", title: "Funny moments", line: "A record scratch, a dramatic zoom or crickets on the funny bit.", gets: "A short clip with the sound and zoom on the moment")]
        case "thinking": return [Job(id: "untangle", title: "Plan my day", line: "Your to-dos as a timed plan that fits how you feel today.", gets: "A plan with times, ticked off as you go")]
        case "sorted": return [Job(id: "warranty", title: "Warranties and receipts", line: "File receipts and get warned before a warranty or return date ends.", gets: "Receipts kept with their end dates and a reminder")]
        case "scrub": return [Job(id: "faceemoji", title: "Cover faces with emoji", line: "Pick an emoji for each face, or leave a face showing.", gets: "A photo that's fun to share and keeps people private")]
        default: return []
        }
    }

    /// Audio Editor: a recording chosen here goes along to whichever job is opened, one after another.
    @State private var file: URL?
    private var tool: Tool? { TOOLS.first { $0.id == id } }

    var body: some View {
        ToolPage(title: tool?.name ?? "", subtitle: L("What would you like to do?")) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if id == "audiostudio" { fileCard }
                ForEach(Self.jobs(id)) { j in ToolJobCard(job: j, big: true, file: file) }
                if id == "speechnotes" { SavedNotesList(kind: nil, most: 5) }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .handoff("audiostudio") { p in file = ToolHandoff.fileURL(p) }
    }

    private var fileCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if let f = file {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
                    Text(f.lastPathComponent).font(HandyFont.bodyStrong).lineLimit(1).truncationMode(.middle).accessibilityIdentifier("hub-file")
                    Spacer()
                    Button { file = nil } label: { Image(systemName: "xmark.circle.fill").font(.nunito(size: 22)).foregroundStyle(HandyColor.textSecondary) }.buttonStyle(.plain).accessibilityLabel(L("Remove"))
                }
                Text(L("Now pick a job. It opens with this recording.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            } else {
                Text(L("Choose it once, use it in every job below.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HStack(spacing: HandySpacing.s8) {
                    PickAnyFileButton(accepts: [.audio, .movie, .mpeg4Movie]) { file = $0 }
                    FromVideosButton { file = $0.first }
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }
}

/// One job, as a card that opens its full tool: icon, plain name, what it's for, and what you'll get.
struct ToolJobCard: View {
    let job: ToolHub.Job
    var big = false
    var file: URL?

    var body: some View {
        // The file is handed over as the page opens; without one the job asks for it as always.
        NavigationLink(value: job.id) {
            HStack(alignment: .top, spacing: HandySpacing.s12) {
                ToolIconBadge(id: job.id, symbol: TOOLS.first { $0.id == job.id }?.icon ?? "wrench.and.screwdriver.fill", size: big ? 52 : 40)
                VStack(alignment: .leading, spacing: 4) {
                    Text(L(job.title)).font(big ? HandyFont.cardTitle : HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(L(job.line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Label(L(job.gets), systemImage: "arrow.turn.down.right").font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textSecondary).padding(.top, 4)
            }
            .multilineTextAlignment(.leading)
            // Same rows as File options: a calm surface card with a soft shadow.
            .padding(.horizontal, HandySpacing.s16).padding(.vertical, HandySpacing.s12)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .shadow(color: .black.opacity(0.06), radius: 10, y: 3)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .simultaneousGesture(TapGesture().onEnded { if let file { ToolHandoff.shared.put(.video(file), for: job.id) } })
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("job-\(job.id)")
    }
}

/// "Also in this tool": the jobs that moved in here, at the foot of the main tool, so they're easy to find.
struct AlsoInThisTool: View {
    let hub: String
    var body: some View {
        let jobs = ToolHub.jobs(hub)
        if !jobs.isEmpty {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Also in this tool")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                ForEach(jobs) { j in ToolJobCard(job: j) }
            }
        }
    }
}
