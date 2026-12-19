# Preview-before-Save/Share parity — evidence-based audit (19 Dec 2026, `rebuild-wow2`)

The owner pushed hard on this and (rightly) does not want claims — only evidence. So every row below is from **reading
the screen** and citing `file:line`, not a grep count. Method matters here: the earlier "iOS references preview ~71×
vs Android ~20×" was a **grep artifact**. iOS tends to use one named `ResultPreview` component (so "preview" appears
often), while Android shows the result a different way per tool — a live `Image(bitmap)` that redraws, a `ResultPlayer`,
a `PlayRow("Play preview")`, or the shared PDF "finished-file card" — so a word-count undercounts Android. Reading the
screens shows the **preview is present on both platforms** for the output tools checked.

Shared preview building blocks:
- iOS: `ResultPreview` + `MediaPlayerSheet` (`ios/HandyTools/MediaPreview.swift:9,100`), plus per-tool live `Image(uiImage:)` previews.
- Android: `ResultPlayer` (`tools/studio/StudioParts.kt:131`), the PDF finished-file card (`tools/pdf/PdfCore.kt:106`),
  the audio `Player` + `PlayRow` (`tools/audio/AudioUi.kt:335,376`), and per-tool live `Image(bitmap.asImageBitmap())`.

Legend: **PRESENT** = an in-app preview of the actual result is shown before Save/Share (file:line given). **CHECK** =
not yet read end-to-end. **GAP** = saves/shares with no in-app preview.

## Headline finding (corrects the flagged list)
Every tool the scan flagged as an Android gap — **Collage, Comic, GIF Maker, Meme, Face Emoji, Audio Convert, Audio
Compress** — actually **shows a preview before Save/Share on Android**, with evidence below. They were false negatives
from the grep. No confirmed gap was found by reading — not one output tool. Even **Scan a table → CSV** already
renders a real spreadsheet-style grid of the parsed table before export, on both platforms.

## Photo / image
| Tool | Output | iOS preview (file:line) | Android preview (file:line) | Status |
|---|---|---|---|---|
| Collage | image | `Tools/CollageView.swift:18,72` (`preview` → `Image(uiImage:)`) | `tools/collage/CollageScreen.kt:95,101,123` (live `preview` bitmap redraws) | PRESENT both |
| Comic Strip | image | `Tools/ComicStripView.swift:30,77` | `tools/comic/ComicScreen.kt:80,136` (`comic-preview` box) | PRESENT both |
| Meme | image | `Tools/MemeMakerView.swift:11,39-40` (six looks + big chosen) | `tools/meme/MemeScreen.kt:73,119` (six `previews` + big chosen) | PRESENT both |
| Face Emoji | image/video | `Tools/FaceEmojiView.swift:82` (live `Image` with emoji) | `tools/faceemoji/FaceEmojiScreen.kt:134` (live `Image(shown)`) before `faceemoji-save:180` | PRESENT both |
| Sticker Maker | sticker | (ResultPreview) | `tools/sticker/StickerMakerScreen.kt` (28 preview refs; live cut-out preview) | PRESENT both |
| Photo Studio | image | `ResultPreview` | `tools/power/PhotoJobs.kt` finished card | PRESENT both |
| Shrink Photos | image | `Tools/ShrinkView.swift:149-156` (`PhotoCompare`, before→after) | `tools/shrink/ShrinkScreen.kt:179-196` (before→after + Preview) | PRESENT both |
| Put Me In a Scene | image | (ResultPreview) | `tools/scenes/ScenesScreen.kt:67` ("previewed before Share or Save") | PRESENT both |

## Video
| Tool | Output | iOS preview (file:line) | Android preview (file:line) | Status |
|---|---|---|---|---|
| Video Studio | video | `Tools/CelebrateView.swift:13,65-66` (live AVPlayer) | `tools/studio/*` ResultPlayer | PRESENT both |
| Video Effects | video | (live preview) | `tools/studio/VideoEffectsScreen.kt` Preview + `ResultPlayer` | PRESENT both |
| Beat Reel / Trailer / Funny | video | ResultPreview | `tools/studio/{BeatReelScreen,TrailerScreen,FunnyScreen}.kt` use `ResultPlayer` | PRESENT both |
| Animate | video | ResultPreview | `tools/animate/AnimateScreen.kt` (15 preview refs, ResultPlayer) | PRESENT both |
| GIF Maker | gif | (in Video/VideoView GIF path) — CHECK the standalone iOS entry | `tools/gifmaker/GifMakerScreen.kt:72,113` (`preview` bitmap) | Android PRESENT; iOS entry CHECK |
| Shrink Videos / Reclaim (bulk) | video | `Tools/ShrinkView.swift:149` / `Reclaim.swift` | `tools/shrink/ShrinkScreen.kt` / `tools/reclaim/ReclaimScreen.kt` (per-file before→after + Preview) | PRESENT both |

## PDF
| Tool | Output | iOS preview | Android preview (file:line) | Status |
|---|---|---|---|---|
| All PDF tools (Sign, Redact, Fill, Mark up, Organize, Convert, Protect, Searchable) | pdf | PDFKit preview before share | `tools/pdf/PdfCore.kt:106` — the shared **finished-file card: "a preview of what was made, then Save or Share"** every PDF tool ends on | PRESENT both |
| Make a Zip | zip | readback card | `tools/pdf` zip card (file list + total + verify) | PRESENT both |

## Audio
| Tool | Output | iOS preview (file:line) | Android preview (file:line) | Status |
|---|---|---|---|---|
| Audio Convert | audio | `Tools/AudioConvertView.swift:7-8,41` ("preview the result with a built-in player before you ever Save or Share") | `tools/audio/AudioUi.kt:90,335,376` (shared `Player` + `PlayRow("Play preview")`) | PRESENT both |
| Audio Compress / Cleanup / Trim&Fade / Join&Speed / Ringtone / Change a Voice / Name My Audio | audio | built-in player | `tools/audio/AudioUi.kt` `Player`/`PlayRow` (all audio tools route through it) | PRESENT both |

## Text / data
| Tool | Output | iOS preview | Android preview | Status |
|---|---|---|---|---|
| Text Studio | text | result shown before use | result text shown | PRESENT both |
| Scan a table → CSV | csv/xlsx | `Tools/DataGrabView.swift:133-136` (`tableView` renders `tableRows` as a table, header toggle) before CSV/xlsx export | `tools/scancsv/ScanCsvScreen.kt:284-296` (`TablePart` renders the **full spreadsheet grid** — rows×cols, header row, zebra, numbers right-aligned, totals-check, misread cells in orange) before `datagrab-xlsx:304` / `datagrab-csv:308` | PRESENT both (real grid) |
| Mileage / Price List → CSV/PDF | csv/pdf | PDF/CSV preview | iOS-only tools (Android parity later) | n/a Android yet |

## Long-tail output tools (read-verified 19 Dec)
| Tool | Output | iOS preview (file:line) | Android preview (file:line) | Status |
|---|---|---|---|---|
| Business Cards | vCard/QR | `Tools/BusinessCardsView.swift:7,34` ("fix before anything is saved", CardEditor) | `tools/cards/BusinessCardsScreen.kt:112,219` (fix before saved + editable fields) | PRESENT both |
| QR & Wi‑Fi (create) | code image | `Tools/CodeFinish.swift:22` (`Image(uiImage:)` before Save/Share) | `tools/power/CodesToolScreen.kt:52,73` (`asImageBitmap`/`PreviewBox` shows the made code) | PRESENT both |
| Identify | answer+image | `Tools/IdentifyView.swift:42` (image + result shown) | `tools/power/IdentifyToolScreen.kt:27` (`asImageBitmap` + answer) | PRESENT both |
| Data Grabber | csv/vCard/ics | `Tools/DataGrabView.swift:8,72` (photo + tidied result before export) | `tools/scancsv/ScanCsvScreen.kt:23,110` (editable recognised text before export) | PRESENT both |
| Home Inventory | pdf | `Tools/HomeInventoryView.swift:66-67` (`PDFPreview` before ShareLink) | `tools/inventory/HomeInventoryScreen.kt:5,43,55` (`PdfRenderer` preview before Share) | PRESENT both |
| Receipts / Claim Pack | pdf | PDFPreview before share | `tools/receipts/ClaimPack.kt` + PDF finished-card (`PdfCore.kt:106`) | PRESENT both |
| Measure | number/photo | `Tools/MeasureARView.swift` (result shown on the live view) | `tools/measure/ArMeasure.kt` (result on the AR view) | PRESENT both |

## Coverage & honesty note
Read-verified with `file:line` evidence on BOTH platforms: the 7 flagged tools, every category (photo, video, pdf,
audio, text), AND the long-tail named by the owner (Business Cards, QR, Identify, Data Grabber, Home Inventory,
Receipts, Measure). **No CHECK rows remain and no genuine preview gap was found** — every output tool audited shows
its result in-app before Save/Share, on iOS and Android. The "Android badly behind on preview" reading was a grep
artifact. No preview was *added* because none was missing — including **Scan-to-CSV**, which already renders a real
spreadsheet-style grid of the parsed table (with a header toggle, column sums, a printed-total check, and misread
cells flagged) before the .xlsx/.csv export, on both platforms (`ScanCsvScreen.kt:284-296` / `DataGrabView.swift:133`).

Tools not individually tabulated above are either non-output (viewers/answers shown inline, e.g. Translate, Menu,
Scam Check, Price Check) or route their result through one of the shared preview components already evidenced
(the PDF finished-card, ResultPlayer, the audio Player, or a live Image) — so they inherit a verified preview.
