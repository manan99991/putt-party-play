# Tenzy file formats

What Tenzy does with each of the most used and most searched-for file kinds, on iPhone and Android.
List built from the common-extension lists at fileinfo.com (Common File Types), webnots.com (Top 100 file extensions) and computerhope.com (most common file types), plus the kinds people ask "how to open" most.

D = done (real preview from the bytes, the right tools, a sensible conversion). P = partial (real preview or plain sentence, but no conversion or no rich view yet). M = missing (only the plain "can't show this yet" page with Open with and Ask us to support this). Never a hex dump on any of them.

**93 kinds.** Before (26 Dec): iPhone 82 done / 6 partial / 5 missing; Android 67 done / 15 partial / 11 missing.  
After formats-100: iPhone 86 done / 6 partial / 1 missing; Android 77 done / 10 partial / 6 missing.

| Kind | Group | Open / preview | Convert to | Tools | iPhone before | iPhone now | Android before | Android now |
|---|---|---|---|---|---|---|---|---|
| pdf | Documents | PDFKit / PdfRenderer pages | images, text, smaller PDF | PDF tools, sign, merge, scan | D | D | D | D |
| doc | Documents | Word 97 text | PDF | Text tools | D | D | D | D |
| docx | Documents | QuickLook / own reader | PDF, text | Text tools | D | D | D | D |
| xls | Documents | QuickLook / OldOffice | CSV, PDF | Sheet tools | D | D | D | D |
| xlsx | Documents | QuickLook / own reader | CSV, PDF | Sheet tools | D | D | D | D |
| ppt | Documents | QuickLook / name only | PDF | - | D | D | P | P |
| pptx | Documents | QuickLook / slide text | PDF | Text tools | D | D | D | D |
| odt | Documents | QuickLook / own reader | PDF, text | Text tools | D | D | D | D |
| ods | Documents | QuickLook / own reader | CSV | Sheet tools | D | D | D | D |
| odp | Documents | QuickLook / slide text | PDF | Text tools | D | D | D | D |
| rtf | Documents | QuickLook / text | PDF, text | Text tools | D | D | P | P |
| txt | Documents | Text view | PDF | Text tools | D | D | D | D |
| md | Documents | Text view | PDF | Text tools | D | D | D | D |
| csv | Documents | Table | XLSX, PDF | Sheet tools | D | D | D | D |
| tsv | Documents | Table | CSV, XLSX | Sheet tools | D | D | D | D |
| pages | Documents | QuickLook / preview picture | PDF | - | D | D | P | P |
| numbers | Documents | QuickLook / preview picture | PDF | - | D | D | P | P |
| key | Documents | QuickLook / preview picture | PDF | - | D | D | P | P |
| epub | Documents | Book reader | text | Reader | D | D | D | D |
| mobi | Documents | Book reader | text | Reader | D | D | D | D |
| azw3 | Documents | Book reader (no DRM) | text | Reader | D | D | D | D |
| xps | Documents | Text of the pages | text | Text tools | P | P | P | P |
| jpg | Images | Picture | PNG, PDF, HEIC | Photo tools | D | D | D | D |
| png | Images | Picture | JPG, PDF | Photo tools | D | D | D | D |
| heic | Images | Picture | JPG | Photo tools | D | D | D | D |
| heif | Images | Picture | JPG | Photo tools | D | D | D | D |
| webp | Images | Picture | JPG, PNG | Photo tools | D | D | D | D |
| gif | Images | Animated picture | MP4, frames | Photo tools | D | D | D | D |
| bmp | Images | Picture | JPG, PNG | Photo tools | D | D | D | D |
| tiff | Images | Picture (multi-page) | JPG, PDF | Photo tools | D | D | D | D |
| svg | Images | Drawing | PNG | - | D | D | P | P |
| ico | Images | Picture | PNG | Photo tools | D | D | P | D |
| avif | Images | Picture | JPG | Photo tools | D | D | D | D |
| dng | Images | RAW picture | JPG | Photo tools | D | D | D | D |
| cr2 | Images | RAW (embedded preview) | JPG | Photo tools | D | D | D | D |
| cr3 | Images | RAW (embedded preview) | JPG | Photo tools | P | P | P | P |
| nef | Images | RAW (embedded preview) | JPG | Photo tools | D | D | D | D |
| arw | Images | RAW (embedded preview) | JPG | Photo tools | D | D | D | D |
| orf | Images | RAW (embedded preview) | JPG | Photo tools | D | D | D | D |
| raf | Images | RAW (embedded preview) | JPG | Photo tools | D | D | D | D |
| psd | Images | Flattened picture | JPG, PNG | Photo tools | D | D | M | D |
| jxl | Images | Picture (iOS 17+) / plain sentence | JPG | Photo tools | P | P | M | M |
| mp3 | Audio | Player | M4A, WAV | Audio tools, transcribe | D | D | D | D |
| m4a | Audio | Player | MP3, WAV | Audio tools, transcribe | D | D | D | D |
| aac | Audio | Player | M4A, MP3 | Audio tools | D | D | D | D |
| wav | Audio | Player | M4A, MP3 | Audio tools | D | D | D | D |
| aiff | Audio | Player | M4A, MP3 | Audio tools | D | D | D | D |
| caf | Audio | Player | M4A | Audio tools | D | D | D | D |
| flac | Audio | Player | M4A, MP3 | Audio tools | D | D | D | D |
| ogg | Audio | Player (decoded) | M4A | Audio tools | D | D | D | D |
| opus | Audio | Player (decoded) | M4A | Audio tools | D | D | D | D |
| wma | Audio | Converted, then played | M4A | Audio tools | D | D | D | D |
| amr | Audio | Player / convert | M4A | Audio tools | P | P | D | D |
| 3gp | Audio | Player (sound-only 3GP) | M4A | Audio tools | D | D | D | D |
| mid | Audio | Rendered to sound / player | M4A | - | D | D | D | D |
| mp4 | Video | Player | GIF, M4A, smaller MP4 | Video tools | D | D | D | D |
| mov | Video | Player | MP4 | Video tools | D | D | D | D |
| m4v | Video | Player | MP4 | Video tools | D | D | D | D |
| mkv | Video | Moved into MP4 / player | MP4 | Video tools | D | D | D | D |
| webm | Video | Web player / MP4 | MP4 | Video tools | D | D | D | D |
| avi | Video | Converted to MP4 | MP4 | Video tools | D | D | D | D |
| wmv | Video | Converted to MP4 | MP4 | Video tools | D | D | D | D |
| flv | Video | Converted to MP4 | MP4 | Video tools | D | D | D | D |
| 3gp (video) | Video | Player | MP4 | Video tools | D | D | D | D |
| mpg/vob | Video | Converted to MP4 | MP4 | Video tools | D | D | D | D |
| ts/m2ts | Video | Converted to MP4 | MP4 | Video tools | D | D | D | D |
| zip | Archives | File list, each opens | - | Unzip | D | D | D | D |
| rar | Archives | File list (iOS) / plain sentence | unzip | Unzip | D | D | M | M |
| 7z | Archives | File list, each opens | unzip | Unzip | D | D | D | D |
| tar | Archives | File list | unzip | Unzip | D | D | D | D |
| gz | Archives | File list / the file inside | unzip | Unzip | D | D | D | D |
| bz2 | Archives | The file inside (iOS) / sentence | unzip | Unzip | D | D | M | M |
| xz | Archives | The file inside (iOS) / sentence | unzip | Unzip | D | D | M | M |
| iso | Archives | Disc file list | - | - | M | D | M | P |
| dmg | Archives | Plain sentence + Open with | - | - | M | M | M | M |
| json | Data/web | Pretty text | CSV | Text tools | D | D | D | D |
| xml | Data/web | Text | - | Text tools | D | D | D | D |
| html | Data/web | Web page | PDF | Text tools | D | D | D | D |
| yaml | Data/web | Text | - | Text tools | D | D | D | D |
| ics | Data/web | Events as cards | Add to Calendar | - | D | D | P | D |
| vcf | Data/web | Contacts as cards | Add to Contacts | - | D | D | P | D |
| eml | Data/web | Readable mail | PDF, text | Text tools | D | D | P | D |
| msg | Data/web | Readable mail (iOS) / name only | text | - | D | D | M | M |
| srt/vtt | Data/web | Subtitle lines with times | text | Text tools | P | P | P | D |
| kml/gpx | Data/web | Places + track length | Show on the map | - | P | P | P | D |
| sqlite | Data/web | Tables | CSV | - | D | D | D | D |
| log | Data/web | Text | - | Text tools | D | D | D | D |
| ttf | Fonts | The font itself (sample sheet) | - | - | M | D | M | D |
| otf | Fonts | The font itself (sample sheet) | - | - | M | D | M | D |
| woff | Fonts | Unwrapped, then shown | TTF | - | M | D | M | D |
| code (py, js, swift...) | Code | Text | - | Text tools | D | D | D | D |
| apk | Apps | Name, version, permissions (describe only) | - | - | D | D | D | D |
| ipa | Apps | Listed (describe only) | - | - | D | D | P | P |

## Still to do
- RAR, BZ2, XZ on Android: unpack in Tenzy (iPhone already does). Needs a small Java/Kotlin reader (RAR5 is licence-restricted: use the free unrar-free/junrar only for RAR4, or Open with).
- DMG on both: Apple's disk image needs Apple's tools; stays a plain sentence + Open with.
- JPEG XL on Android: no decoder in Android; stays a plain sentence until a small LGPL/BSD decoder is worth its size.
- ISO on Android lists files but doesn't open them one by one yet.
- msg (Outlook) on Android, pptx slide pictures, iWork bodies (Apple-private format; the preview picture inside is shown).
- AMR on iPhone 17+ plays only through the converter path.

## Samples and tests
- `.github/tools/formats/make-formats.py OUT` makes one sample of every kind above that the bug-hunt corpus doesn't already make, and appends them to the corpus manifest (both file sweeps pick them up).
- iPhone: `FormatsSweepTests` (fixtures `ios/HandyToolsTests/Fixtures/fmt-*`). Android: `FormatReadersTest` (plain tests).
