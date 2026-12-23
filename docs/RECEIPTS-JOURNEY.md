# Several receipts at once

One journey, the same words on iPhone and Android. It starts when two or more photos come in, from any door: Home, Files, Open in, the
Share sheet, a drop, Build your own. What a file is comes from the file, not its name (JPEG, PNG, HEIC, WebP, GIF, TIFF, BMP, AVIF).

Status, 23 Dec: built for iPhone. The four test files go through Files, Open in, the Share sheet's hand-off, a drop, an alert and the photo
picker's hand-off to an .xlsx that is opened and read back (run 51327174258). Not checked: iPhone's own Share sheet and Photos picker by hand.

## 1. The page that opens

First row, above Open, as soon as one receipt is seen:

| When | Words |
| --- | --- |
| Looking | Looking for receipts… (with a bar) |
| Title | Read 1 receipt / Read 4 receipts |
| Line | Check them, then add to your expense sheet or send as Excel |
| Small note, still reading | Still looking… |
| Small note, all are receipts | These are receipts |
| Small note, only some | 3 of 5 photos are receipts |
| The reader didn't answer | Try reading them again / 1 photo couldn't be read just now. / 2 photos couldn't be read just now. |

Below it: Open, then every job that takes several photos (collage, video, one PDF…). None behind "Something else". A tool gets all the photos.

## 2. Check your receipts

| Part | Words |
| --- | --- |
| Title | Check your receipts |
| Line | Tap anything that isn't right and change it. |
| Bar | Reading photo 2 of 4 (with time left), Stop |
| Card | the photo small, shop, date, total, tax; unsure fields marked; ✕ leaves it out, "Put it back · shop" undoes |
| Held back | 1 needs a look first. Fix it above, or tick that it's right. / 2 need a look first. Fix them above, or tick that they're right. |
| Same receipt twice | 1 photo is the same receipt again. It counts once. / 2 photos are the same receipts again. They count once. |
| Not receipts | 1 photo isn't a receipt, so it's left out. / 2 photos aren't receipts, so they're left out. |
| Not read | 1 photo couldn't be read just now. / 2 photos couldn't be read just now. + Try again |
| None at all | No receipts here / Go back to see what else you can do with these photos. |

A reader that doesn't answer is never called "not a receipt".

## 3. Where they go

| Button | What it does |
| --- | --- |
| Add 4 to my expense sheet | into this month's sheet; "4 receipts added to “Expenses December 2026”." A receipt already there isn't added again: "1 were already in it." |
| Open my sheets | after adding |
| Send 4 as Excel | first the file as a table ("Your Excel file": date, shop, tax, total, and a sum), then Share. An .xlsx called "Receipts 2026-12-23": Date, Merchant, Total, Tax, Currency, Payment, Category, Receipt #, From |

## In the Share sheet

"Read 4 receipts" is the first row there too. It opens Tenzy straight on step 2.

## A mix of kinds

Photos and PDFs together: "The 3 photos", "The 2 PDFs" (each opens that kind's full page with all of them), then each file with a small picture.

## The test files

`ios/HandyToolsTests/Fixtures`: harbour-cafe.jpg, pine-hardware.png, lakeside-books.webp, corner-market.webp (15 to 21 KB, made up).

| Date | Shop | Total | Tax |
| --- | --- | --- | --- |
| 2026-12-14 | HARBOUR CAFE | 8.93 | 0.68 |
| 2026-12-16 | PINE HARDWARE | 22.44 | 1.71 |
| 2026-12-18 | LAKESIDE BOOKS | 21.43 | 1.63 |
| 2026-12-19 | CORNER MARKET | 14.16 | 0.41 |
