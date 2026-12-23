# Android: the last test before the store, by someone who fixed none of these tools

Cases written on 23 Dec 2026 before reading any of the fixers' tests. Each says what an ordinary person would expect. Results go in the last column.

Phone: Android 14 emulator, driven one tap at a time from outside the app. "Free" is a second phone without Pro. All files are made up.

## The cases

| # | What the person does | What they'd expect |
|---|---|---|
| H1 | Opens Tenzy for the first time, free, no permissions given | Told what it is, gets to Home without being stuck |
| H2 | Reads Home; taps each thing on it once | Everything leads somewhere, nothing repeated or cut |
| H3 | All helpers: reads the whole list, opens each of group A's tools | Every one opens on a page that says what to do |
| H4 | Types what they need: "make photo smaller", "sign a pdf", "what did I spend", "scan", "qr", "asdfgh" | The right tool first; plain words when nothing fits |
| H5 | Largest text size | Nothing broken in two or cut ("Medicines") |
| S1 | Shares one crooked dark receipt (IMG_2041) | Offered receipt jobs first. Greenfield Hardware, 11/28/2026, $186.38, tax 13.41, four items |
| S2 | Shares four receipts, one in euro, one in rupees, one with a very long name | One sheet with four rows: 186.38 USD, 16.55 EUR (not 20.00), 1065.76 INR, 118.45 USD, right dates (3 Dec, not 12 March). Currencies never added together |
| S3 | Shares a blurred receipt | Says it can't read it, or marks what it isn't sure of |
| S4 | Shares 30 photos | Sensible jobs for 30, all 30 used or told how many |
| S5 | Shares a 40-page PDF | PDF jobs; the page count is right |
| S6 | Shares a PDF with a password | Asks for it, wrong one is said to be wrong, right one works |
| S7 | Shares an iPhone photo (HEIC) | Opens; can become a JPG that opens anywhere |
| S8 | Shares a screenshot of a table | Offers a spreadsheet; 6 orders, 5 columns, amounts right |
| S9 | Shares files with no ending: a PDF called "statement", a photo called "photo_from_mum" | Known for what they are |
| S10 | Shares an empty PDF, a broken photo | Said in plain words, no crash |
| S11 | Shares a mix: photo, PDF, video | Offered what works for all, or told why not |
| S12 | Shares Excel, Word, German CSV, zip | Shown readable; 1.234,50 not mangled |
| S13 | Shares text and a link | Useful jobs |
| P1 | Shrinks a photo under 500 KB; Hide where it was taken | File under 500 KB, no GPS inside |
| P2 | PDF: keep pages 38-40, join two, shrink, sign | Pages right when opened |
| P3 | PDF: takes a password off, puts one on | Opens without; asks again with |
| P4 | Scan / Documents: crooked bill photo | Straight, readable; amount due 75.45, due Jan 9, 2027 |
| P5 | Copy a table to Excel | See S8 |
| P6 | Join three chat screenshots | One long picture, 45 messages, none doubled or lost |
| P7 | QR code photographed at an angle | Wi-Fi name and password read |
| P8 | Video: trim, shrink, no sound; a clip with no sound; an upright .mov | Length, size, turned the right way |
| P9 | Hide faces, redact numbers | Really covered in the saved file |
| P10 | GIF, collage from 30 photos, slideshow | Made, with the right number |
| P11 | Clean up: duplicates (holiday 16/17, 23/24) | Finds the two pairs, never takes both |
| B1 | Build your own: picks steps by hand, runs, saves, finds it again in My stuff | Works the next day |
| B2 | Describe it: 20 sentences a person might type, some impossible | Builds what was said, or says plainly what it can't |
| B3 | Show it once | Repeats what was shown |
| A1 | Smart autoruns: reads each, turns one on, Test run | Explains itself, asks for permission, test proves it |
| X1 | No internet: receipts, PDF, scan, translate | On-phone jobs work; others say what they need |
| X2 | Denies photos, camera, notifications | Told what is missing, a way to fix it, not stuck |
| X3 | Phone nearly full | Said so, nothing lost |
| X4 | Turns the phone, leaves mid-job, comes back, phone closes the app | Job and typing still there |
| X5 | Spanish, German | No English left in the pages I pass |
| F1 | Free phone: uses a Pro tool, reaches a limit | Told before the work, not after |

