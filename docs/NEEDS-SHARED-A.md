# What the tools need from the shared parts (fix-a)

For the shared-parts fixer. Nothing here is done by me: these files aren't mine.

## Lines to change

Nothing left. What stood here is in the port (61da02a7, 4a534114, fec15120, e60f8244).

## Good to know

- `BillRules.read(text)` says whether a paper is a bill, and gives who it's from, what to pay and by when. A bill is no longer `CaptureKind.RECEIPT`: it is DOCUMENT with `bill = true`, so the expense sheet no longer takes bills as receipts.
- `PaperDates.all(text)` and `PaperDates.key(text)` read every kind of date, over two lines too, with the time beside it.
- `KeptPage` counts how many screens show a page, so a page opened over itself (from a notification) stays alive.
- The plans in Think it through (`ThinkStarts`) only start from English words, like the rest of that reader, so their sentences aren't in the list below.

## New texts

All in translations.json.
