import SwiftUI

/// Shown once, right before iPhone's own location prompt, when someone turns on "Save my spot automatically"
/// (9 Dec, Manan: ask for Always only when Parking is switched on, and say plainly why and that it stays private).
/// Apple's prompt can't be explained inside itself, so this page does it in plain words first.
struct ParkingWhyAlways: View {
    /// true: go on to iPhone's prompt. false: not now.
    let done: (Bool) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s16) {
            HStack {
                Spacer()
                Button { done(false) } label: {
                    Image(systemName: "xmark").font(.nunito(size: 15, weight: .bold)).padding(10)
                        .background(HandyColor.textSecondary.opacity(0.15), in: Circle())
                }.accessibilityLabel(L("Close")).accessibilityIdentifier("why-always-close")
            }
            Image(systemName: "car.side.arrowtriangle.down.fill").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Save where you parked, by itself")).font(HandyFont.title)
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                row("location.fill", L("Why “Always”"), L("iPhone tells Tenzy when you've arrived somewhere, even when Tenzy is closed. That only works with location set to Always."))
                row("lock.shield.fill", L("It stays on your phone"), L("Your parking spot is kept on this phone and never sold. Tenzy has no servers that could see it."))
                row("battery.100", L("Light on battery"), L("Tenzy asks for your location once, saves about where the car is, and stops. Nothing runs while you drive."))
                row("hand.tap.fill", L("What to tap"), L("Choose “Allow While Using App”. When iPhone asks again, choose “Change to Always Allow”."))
            }
            Spacer(minLength: 0)
            Button { done(true) } label: { Text(L("Continue")).frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("why-always-continue")
            Button { done(false) } label: { Text(L("Not now")).frame(maxWidth: .infinity) }
                .compactButton().accessibilityIdentifier("why-always-later")
        }
        .padding(HandySpacing.s20)
        .presentationDetents([.large])
    }

    private func row(_ icon: String, _ title: String, _ body: String) -> some View {
        HStack(alignment: .top, spacing: HandySpacing.s12) {
            Image(systemName: icon).font(.nunito(size: 18, weight: .semibold)).foregroundStyle(HandyColor.accent).frame(width: 26)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(HandyFont.bodyStrong)
                Text(body).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}
