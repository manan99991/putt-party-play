# What the tools need from the shared parts (fix-b)

For the shared-parts fixer. These files aren't mine. What is already done is off the list, and every text I added is in translations.json now.

| Where | Change | Why |
|---|---|---|
| tools/builder/Chain.kt, `receipt-to-row` | "Read a receipt into your expenses" needs a step that adds it to a sheet (`EXPENSE_ROW`, as in the receipts run), or a name that doesn't promise one | Bug 19: the reading is right now, but nothing is kept anywhere |
| ui/Several.kt | `"pricelist" to Several(together = I)` (it reads up to 10 photos of a list) and `"audiotags"` from `inTurn` to `together` (several are named in one list) | So they are offered for several files |
| ui/HomeScreen.kt, `HTool("parked", ...)` | Add the search words "meter", "parking meter", "paid parking" | The meter is on the parking page now |
