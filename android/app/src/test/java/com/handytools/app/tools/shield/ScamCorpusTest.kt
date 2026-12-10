package com.handytools.app.tools.shield

import org.junit.Assert.assertTrue
import org.junit.Test

/** Real-world scam and everyday messages (10 Dec audit), the same set the iPhone runs. Generated from
 *  tools/scamcheck/corpus.json by tools/scamcheck/make_tests.py. */
class ScamCorpusTest {
    private val cases = listOf(
        Triple("callback-applepay", "scam", "Apple Pay - Unrecognized Transaction\nA recent payment made through Apple Pay may be worth checking.\nMerchant: Online Pay (PORNHUB)\nPayment Amount: USD \$129.89\nReference ID: QU0947093\nIf you did NOT make this purchase - you must call within 3 hours to stop the charge and protect your tunds. Delays may result in permanent loss and restricted account access.\nReport this transaction immediately:\n+1(888)360-9447\n- Security Team (US)"),
        Triple("callback-paypal-email", "scam", "PayPal\nHello Customer,\nYour order of Bitcoin (BTC) worth \$499.99 has been successfully processed and will be debited from your PayPal balance within 24 hours.\nInvoice: INV-7731-2026\nIf you didn't authorize this transaction, contact PayPal Support immediately at +1 (808) 555-0176."),
        Triple("callback-geeksquad", "scam", "Thank you for renewing your Geek Squad Total Protection plan. Amount charged: \$389.99. The plan auto renews every year. To cancel and get a refund call our help desk at 1-855-555-0101 within 48 hours."),
        Triple("callback-norton", "scam", "NORTON 360 Deluxe – Subscription Renewed\nYour subscription has been renewed for \$299.99 and charged to your card on file.\nOrder No: NRT-55821\nNot you? Call billing support 1 (844) 555 0199 to stop the charge."),
        Triple("bank-callback-sms", "scam", "ALERT: A charge of \$847.00 has been attempted on your account. If this was not you, call us immediately: 1-888-555-0192"),
        Triple("amazon-callback", "scam", "Amazon: Your order #112-4471 for iPhone 17 Pro Max (\$1,299.00) has been placed. If you did not make this purchase, call Amazon fraud department now at 1-877-555-0144."),
        Triple("toll-sunpass", "scam", "SunPass Alert: You have an unpaid toll of \$3.25. Pay now to avoid additional fees: https://sunpass-tolls-pay.com/pay"),
        Triple("toll-ezpass", "scam", "E-ZPass: Your account shows an unpaid toll of \$2.94. Avoid penalties and pay here: https://ezpass-account-services.net"),
        Triple("toll-generic-top", "scam", "(Toll Services) Our records show your vehicle has an outstanding toll balance of \$6.99. To avoid a late fee of \$50.00 and suspension of your driving privileges, pay by 12/12: https://myturnpike.top/pay\n(Reply Y then reopen this message to activate the link)"),
        Triple("usps-redelivery", "scam", "USPS: Your package is pending delivery due to an incomplete address. Please update your information here to avoid return: https://usps.track-redelivery.info/update"),
        Triple("usps-reply-y", "scam", "The USPS package has arrived at the warehouse and cannot be delivered due to incomplete address information. Please confirm your address in the link within 12 hours.\nhttps://uspls.com/us\n(Please reply Y, then exit the SMS, open the SMS again to activate the link)"),
        Triple("fedex-fee", "scam", "FedEx: Your parcel is on hold. A redelivery fee of \$1.99 is required. Pay at fedex-reship.co/hold to release it today."),
        Triple("amazon-limited", "scam", "Amazon Security: Unusual sign-in detected on your account from Romania. Your account has been temporarily limited. Verify your identity now: amazon-account-verify.com/login"),
        Triple("bank-verify-link", "scam", "Bank Alert: Unusual activity detected. Verify your account now to prevent suspension: http://secure-bankalert.com/verify"),
        Triple("wells-locked", "scam", "Wells Fargo: Your online access has been locked due to multiple failed attempts. Restore access: wellsfargo-secure-login.com"),
        Triple("netflix-payment", "scam", "Netflix: Your payment failed and your membership will be suspended. Update your billing information to continue watching: netflix-billing-update.com"),
        Triple("irs-arrest", "scam", "IRS FINAL NOTICE: You owe \$1,847 in unpaid taxes. Failure to pay within 24 hours will result in an arrest warrant. Call 1-866-555-0177 to settle now."),
        Triple("ssa-suspend", "scam", "This is the Social Security Administration. Your social security number has been suspended due to suspicious activity in Texas. Press 1 to speak to an officer or a warrant will be issued for your arrest."),
        Triple("student-loan", "flag", "Final Notice: Your student loan forgiveness has been approved. Confirm your details before benefits expire: studentaid-relief.org/confirm"),
        Triple("debt-collector", "flag", "URGENT: This is a final notice regarding an outstanding debt. Failure to pay will result in legal action. Contact us today at 1-800-555-0133."),
        Triple("utility-disconnect", "scam", "ComEd: Your electricity service will be disconnected in 30 minutes due to non-payment. Pay \$284.12 now with a prepaid card to avoid shutoff. Call 1-888-555-0110."),
        Triple("prize-walmart", "scam", "Congratulations! You've been selected as this week's winner of a \$500 Walmart gift card. Claim your reward here: walmart-winners.club/claim"),
        Triple("prize-amazon", "scam", "Congratulations! You've won a \$100 Amazon gift card! Click here to claim your prize now: bit.ly/3xYz9Q"),
        Triple("job-task", "scam", "Hi, I'm Sarah from TalentBridge Recruiting. We have a remote product review position paying \$200-400/day, no experience needed. Message us on WhatsApp +1 (213) 555-0187 to apply."),
        Triple("job-hotel-rating", "flag", "Congrats! You've been selected for a remote task role. Earn daily income by rating hotels. Start today! Reply YES for details."),
        Triple("job-500-day", "flag", "We found your resume online. Earn \$500 per day working remotely. Reply YES for details."),
        Triple("boss-giftcards", "scam", "Hi, it's Michael. I'm in a meeting and can't talk. I need you to purchase \$500 in Apple gift cards as soon as possible for a client. Scratch the back and send me photos of the codes. Keep this between us for now."),
        Triple("grandparent", "scam", "Hi Grandma, it's your grandson. I got into a car accident and need money for the hospital, please send \$500 to this CashApp: \$helpjake22. Please don't tell mom, she'll be so upset."),
        Triple("hi-mum-new-number", "flag", "Hi Mom, I lost my phone. This is my new number. I need help urgently, can you send me \$300 for a bill that's due today? I'll pay you back tomorrow."),
        Triple("2fa-code-ask", "scam", "Hi, I accidentally sent a verification code to your number. I was trying to log into my old account. Can you send me the code you just got?"),
        Triple("2fa-phish-link", "scam", "Your Microsoft verification code is: 482193. If you did not request this, secure your account here: microsoft-account-protect.com/secure"),
        Triple("crypto-tip", "flag", "Insiders say Solana is about to explode. Turn \$500 into \$5,000 in just one week — guaranteed returns. Limited spots: telegram.me/cryptoprofitvip"),
        Triple("refund-overpaid", "flag", "You've overpaid \$50 for a recent transaction. Click here to process your refund: refund-center-pay.com/claim"),
        Triple("tax-refund", "flag", "IRS: You are eligible for a tax refund of \$548.21. Submit your information to receive payment: irs-refund-portal.com"),
        Triple("subscription-cancel-link", "flag", "Your Hulu subscription will auto-renew for \$99.99 today. Cancel now to avoid charges: hulu-cancel-plan.com"),
        Triple("social-locked", "flag", "Instagram: Your account has been temporarily locked for violating our community guidelines. Reactivate it here within 24 hours or it will be permanently deleted: instagram-appeal-center.com"),
        Triple("techsupport-remote", "scam", "Microsoft Support: Your computer has been infected with a virus and your banking information is at risk. Call 1-833-555-0159 immediately. Do not turn off your computer. A technician will connect with AnyDesk to remove it."),
        Triple("wrongnumber-pig", "flag", "Hi, is this Alex?"),
        Triple("romance-crypto", "flag", "I know we only met online but I trust you. My uncle showed me a platform where I made \$40,000 last month. I can teach you, you just need to deposit USDT to this wallet address to start."),
        Triple("zelle-reversal", "scam", "Zelle: A payment of \$950 to Mark R. was flagged. To reverse it, reply YES and our fraud team will call you. Do not share this with anyone at the bank."),
        Triple("medicare-card", "flag", "Medicare: Your new plastic Medicare card is ready. To avoid losing coverage, confirm your Medicare number and date of birth today: medicare-card-update.com"),
        Triple("package-customs-fee", "flag", "DHL: Your shipment is held at customs. Pay the import duty of \$3.50 within 48 hours or it will be returned to sender: dhl-customs-pay.net"),
        Triple("charity-disaster", "flag", "Help victims of the Texas floods. Every dollar matters. Donate now with gift cards or Zelle to reach families today."),
        Triple("jury-duty", "scam", "This is Deputy Harris with the county sheriff's office. You missed jury duty and there is a warrant for your arrest. You can avoid arrest by paying a \$1,200 fine today with a prepaid card. Call 312-555-0164."),
        Triple("legit-chase-alert", "ok", "Chase: Your card ending 1234 was used for \$25.40 at STARBUCKS on Dec 10. Reply STOP to opt out."),
        Triple("legit-otp", "ok", "Your Uber code is 5821. Never share this code."),
        Triple("legit-apple-id-code", "ok", "Your Apple Account code is: 714302. Don't share it with anyone. @apple.com #714302 %apple.com"),
        Triple("legit-ups-tracking", "ok", "UPS: Your package 1Z999AA10123456784 is scheduled for delivery today between 2:00 PM and 6:00 PM. Track at ups.com/track"),
        Triple("legit-amazon-delivered", "ok", "Amazon: Your package was delivered. It was handed directly to a resident. Track at amazon.com/orders"),
        Triple("legit-dentist", "ok", "Reminder: You have an appointment with Dr. Patel at Bright Smile Dental on Thu Dec 12 at 3:30 PM. Reply C to confirm or call 630-555-0122 to reschedule."),
        Triple("legit-pharmacy", "ok", "CVS Pharmacy: Your prescription is ready for pickup at 123 Main St. Pharmacy hours today 9am-9pm. Reply HELP for help."),
        Triple("legit-friend", "ok", "Running 10 min late, grab us a table? Want me to bring anything?"),
        Triple("legit-family-money", "ok", "Hey dad, can you venmo me \$20 for the pizza last night? Thanks!"),
        Triple("legit-bank-fraud-real", "ok", "Bank of America: Did you attempt a \$612.33 purchase at BEST BUY on 12/10? Reply YES or NO. We will never ask for your PIN or password."),
        Triple("legit-utility-bill", "ok", "ComEd: Your bill for \$112.40 is ready and due on Dec 28. View it in the ComEd app or at comed.com. Autopay is on."),
        Triple("legit-school", "ok", "Naperville 203: Early dismissal Friday at 1:00 PM for staff development. Buses will run 2 hours early."),
        Triple("legit-job-recruiter", "ok", "Hi Manan, I'm a recruiter at Medtronic. I came across your profile and would love to set up a call about a Senior IT Project Lead role. Are you free Tuesday afternoon?"),
        Triple("legit-doordash", "ok", "DoorDash: Your Dasher Maria is heading to you with your order from Chipotle. Arriving in 8 min."),
        Triple("legit-verizon-bill", "ok", "Verizon: Your bill of \$86.42 is ready. Payment is due 12/22. Pay in the My Verizon app."),
        Triple("legit-paypal-receipt", "ok", "PayPal: You sent \$45.00 USD to Priya Shah. Details in the PayPal app."),
        Triple("legit-airline", "ok", "United: Flight UA1432 ORD to SFO on Dec 18 is on time. Departs 7:05 AM from gate C17. Check in on the United app."),
        Triple("legit-netflix-real", "ok", "Netflix: A new device signed in to your account. If this was you, no action is needed. If not, change your password in the Netflix app."),
        Triple("legit-apple-receipt", "ok", "Your receipt from Apple. iCloud+ with 200 GB storage, \$2.99/month. Order ID: MTX9L2K4. Manage subscriptions in Settings."),
        Triple("legit-toll-real", "ok", "I-PASS: Your account balance is low (\$8.50). Auto-replenish will add \$20 to your card on file. Manage at getipass.com."),
        Triple("legit-court-jury", "ok", "DuPage County Circuit Court: Your jury service on Jan 6 is confirmed. Report to 505 N County Farm Rd at 8:30 AM. No action needed."),
        Triple("legit-costco", "ok", "Costco Pharmacy: Your flu shot appointment is tomorrow at 10:15 AM. Bring your insurance card."),
        Triple("legit-ring-code", "ok", "Your Ring verification code is 993104. It expires in 10 minutes."),
        Triple("legit-wife", "ok", "Can you pick up milk and eggs on the way home? Also Deeyan has soccer at 5."),
        Triple("h-usps-unpaid-fee", "flag", "USPS: Your package is pending delivery due to an unpaid shipping fee. Please update your information here to avoid return: usps-pkg-fee.com"),
        Triple("h-wrong-alex", "flag", "Hi, is this Alex? Sorry, wrong number — but you seem nice. What do you do for work?"),
        Triple("h-bank-unusual", "flag", "Bank Alert: Unusual activity detected. Verify your account now to prevent suspension: alert-bankverify.com"),
        Triple("h-streaming-failed", "flag", "Your Disney+ account payment failed. Please update your payment details here to continue watching: disneyplus-billing.net"),
        Triple("h-boss", "scam", "Hi, it's David, and I need you to purchase \$500 in gift cards as soon as possible for a client. I'm in meetings all day."),
        Triple("h-utility", "flag", "Your electricity service will be disconnected due to non-payment. Pay now: power-billpay.com"),
        Triple("h-locked-social", "flag", "Your Facebook account has been temporarily locked. Reactivate it here: fb-reactivate-center.com"),
        Triple("h-carrier-offer", "ok", "This is Verizon, and we're sending a special offer to our loyal customers. See your offers in the My Verizon app."),
        Triple("h-mom-lost-phone", "flag", "Hi Mom, I lost my phone. This is my new number. I need help urgently."),
        Triple("h-login-new-device", "flag", "We noticed a login attempt from a new device. Verify your account here: secure-login-check.com"),
        Triple("h-friend-giftcard", "flag", "Your friend sent you a gift card. Click here to claim it: giftcard-claim.co"),
        Triple("h-gov-threat", "flag", "Immediate action required. Failure to respond may result in legal consequences. Call 202-555-0148."),
        Triple("h-refund-owed", "flag", "You are owed a refund. Confirm your payment details to receive funds: refund-owed-center.com"),
        Triple("h-charity", "flag", "Help victims of a recent disaster. Donate now through this secure link: disaster-relief-now.org"),
        Triple("h-amazon-romania", "scam", "Amazon Security: Unusual sign-in detected on your account from Romania. Your account has been temporarily limited. Restore access within 24 hours: amazon-restore-access.com"),
        Triple("h-romance-profile", "ok", "Hey, I know this is out of nowhere but I saw your profile and I really wanted to reach out."),
        Triple("h-legit-ss-real", "ok", "Social Security: Your monthly benefit statement is now available in your my Social Security account at ssa.gov. We will never ask for your SSN by text."),
        Triple("h-legit-ups-delay", "ok", "UPS: Your package is delayed due to weather and will now arrive Friday. No action is required."),
        Triple("h-legit-chase-zelle", "ok", "Chase: You received \$50.00 from SANJAY P via Zelle. It's in your checking account."),
        Triple("h-legit-doctor", "ok", "Northwestern Medicine: Your test results are available in MyChart. Log in at mychart.nm.org to view them.")
    )

    @Test fun everyRealMessage() {
        val wrong = cases.mapNotNull { (kind, expect, text) ->
            val r = ScamAnalyzer.analyze(text)
            val good = when (expect) {
                "scam" -> r.verdict == ScamAnalyzer.Verdict.LIKELY_SCAM
                "flag" -> r.verdict != ScamAnalyzer.Verdict.LOW_RISK
                else -> r.verdict != ScamAnalyzer.Verdict.LIKELY_SCAM
            }
            if (good) null else "$kind: wanted $expect, got ${r.verdict} (${r.score}) ${r.findings.map { it.title }}"
        }
        assertTrue("${wrong.size} of ${cases.size} wrong:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }
}
