import SwiftUI
import UIKit

/// A page of paper to draw on that can be brought closer: two fingers pinch and move it, one finger still draws. (24 Dec: a line of small print
/// in Annotate and Redact was a couple of millimetres high, with no way to come nearer.)
struct ZoomPage<Content: View>: UIViewRepresentable {
    /// The page's shape: another page starts at full view again.
    let page: Int
    @ViewBuilder let content: () -> Content

    func makeCoordinator() -> Coordinator { Coordinator(UIHostingController(rootView: content()), page) }
    func makeUIView(context: Context) -> Holder {
        let s = Holder(), host = context.coordinator.host
        s.inner = host.view; host.view.backgroundColor = .clear; host.safeAreaRegions = []
        s.addSubview(host.view); s.delegate = context.coordinator
        s.minimumZoomScale = 1; s.maximumZoomScale = 5; s.bouncesZoom = true; s.clipsToBounds = true
        s.showsVerticalScrollIndicator = false; s.showsHorizontalScrollIndicator = false; s.delaysContentTouches = false; s.contentInsetAdjustmentBehavior = .never
        s.panGestureRecognizer.minimumNumberOfTouches = 2
        return s
    }
    func updateUIView(_ s: Holder, context: Context) {
        context.coordinator.host.rootView = content()
        if context.coordinator.page != page { context.coordinator.page = page; s.setZoomScale(1, animated: false) }
    }
    final class Holder: UIScrollView {
        weak var inner: UIView?
        override func layoutSubviews() {
            super.layoutSubviews()
            if zoomScale == 1, let inner, inner.frame.size != bounds.size { inner.frame = CGRect(origin: .zero, size: bounds.size); contentSize = bounds.size }
        }
    }
    final class Coordinator: NSObject, UIScrollViewDelegate {
        let host: UIHostingController<Content>; var page: Int
        init(_ h: UIHostingController<Content>, _ p: Int) { host = h; page = p }
        func viewForZooming(in scrollView: UIScrollView) -> UIView? { host.view }
    }
}

/// How high a page is shown: as wide as the screen allows, never higher than fits with the buttons.
enum PageRoom {
    static func height(_ img: UIImage) -> CGFloat {
        let w = min(UIScreen.main.bounds.width, 700) - HandySpacing.gutter * 2
        return min(max(220, w * img.size.height / max(1, img.size.width)), UIScreen.main.bounds.height * 0.56)
    }
}
