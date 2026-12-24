import Foundation
import UIKit

extension AccidentKit {
    /// Where a car was hit, seen from the driver's seat.
    enum Spot: String, Codable, CaseIterable, Identifiable {
        case frontLeft, front, frontRight, left, roof, right, backLeft, back, backRight
        var id: String { rawValue }
        var title: String {
            switch self {
            case .frontLeft: return "Front left"; case .front: return "Front"; case .frontRight: return "Front right"; case .left: return "Left side"; case .roof: return "Roof"
            case .right: return "Right side"; case .backLeft: return "Back left"; case .back: return "Back"; case .backRight: return "Back right"
            }
        }
    }
    static func spots(_ s: Set<Spot>?) -> String { Spot.allCases.filter { s?.contains($0) == true }.map { L($0.title) }.joined(separator: ", ") }

    /// Your own details, typed once and there at the next report. Kept on the phone, readable only while it's unlocked.
    @discardableResult static func myDetails(_ d: Driver? = nil, in folder: URL? = nil) -> Driver? {
        let u = (folder ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]).appendingPathComponent("my-car.json")
        if let d {
            var mine = d; mine.damage = nil       // the damage belongs to one accident
            try? FileManager.default.createDirectory(at: u.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? JSONEncoder().encode(mine).write(to: u, options: [.atomic, .completeFileProtection]); return mine
        }
        return (try? Data(contentsOf: u)).flatMap { try? JSONDecoder().decode(Driver.self, from: $0) }
    }

    /// The sketch on white, with the drawing in the middle and nothing cut off.
    static func sketch(_ strokes: [[CGPoint]], cars: [(at: CGPoint, turn: Double, name: String)], size: CGSize) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 2; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
            UIColor.black.setStroke()
            for s in strokes where s.count > 0 {
                let p = UIBezierPath(); p.lineWidth = 3; p.lineCapStyle = .round; p.lineJoinStyle = .round; p.move(to: s[0]); if s.count == 1 { p.addLine(to: s[0]) }; for q in s.dropFirst() { p.addLine(to: q) }; p.stroke()
            }
            for (i, car) in cars.enumerated() {
                let g = c.cgContext; g.saveGState(); g.translateBy(x: car.at.x, y: car.at.y); g.rotate(by: car.turn * .pi / 180)
                let body = UIBezierPath(roundedRect: CGRect(x: -16, y: -30, width: 32, height: 60), cornerRadius: 9)
                (i == 0 ? UIColor.systemBlue : UIColor.systemRed).setFill(); body.fill()
                // The windscreen shows which way it faces.
                UIColor.white.setFill(); UIBezierPath(roundedRect: CGRect(x: -11, y: -18, width: 22, height: 10), cornerRadius: 3).fill()
                g.restoreGState()
                let t = NSAttributedString(string: car.name, attributes: [.font: UIFont.systemFont(ofSize: 13, weight: .bold), .foregroundColor: UIColor.black]), w = t.size().width
                t.draw(at: CGPoint(x: min(max(4, car.at.x - w / 2), size.width - w - 4), y: min(car.at.y + 34, size.height - 18)))
            }
        }
    }
}
