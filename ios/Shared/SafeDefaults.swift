import Foundation

/// 26 Dec: Tenzy stopped (SIGABRT, NSInvalidArgumentException) saving `Array(x).suffix(5000)` for "smartcollage.used": `suffix` gives an
/// ArraySlice, which isn't a property list, and UserDefaults aborts the app on anything that isn't. These overloads are picked by Swift
/// in place of `set(_ value: Any?, forKey:)` for the types that look like lists or text but aren't property lists, so every such save
/// in the app, its extension and widgets is turned into a plain Array/String at compile time. Anything else goes through `setSafe`.
extension UserDefaults {
    func set<T>(_ value: ArraySlice<T>, forKey key: String) { setSafe(Array(value), forKey: key) }
    func set<T: Hashable>(_ value: Set<T>, forKey key: String) { setSafe(Array(value), forKey: key) }
    func set(_ value: Substring, forKey key: String) { set(String(value), forKey: key) }

    /// Saves `value` if it can be made a property list; otherwise leaves the old value and returns false. Never aborts.
    @discardableResult func setSafe(_ value: Any?, forKey key: String) -> Bool {
        guard let value else { removeObject(forKey: key); return true }
        guard let p = SafeDefaults.plist(value) else { return false }
        set(p as Any, forKey: key)
        return true
    }
}

enum SafeDefaults {
    /// `v` as a property list (String, Number, Bool, Date, Data, and arrays/dictionaries of those with String keys), or nil.
    static func plist(_ v: Any) -> Any? {
        switch v {
        case let s as String: return s
        case let s as Substring: return String(s)
        case let b as Bool: return b
        case let n as NSNumber: return n
        case let i as Int: return i
        case let d as Double: return d
        case let d as Date: return d
        case let d as Data: return d
        case let u as URL: return u.absoluteString
        case let u as UUID: return u.uuidString
        case let a as [Any]: let m = a.compactMap(plist); return m.count == a.count ? m : nil
        case let d as [String: Any]:
            var out: [String: Any] = [:]
            for (k, x) in d { guard let p = plist(x) else { return nil }; out[k] = p }
            return out
        default:
            // ArraySlice, Set and other sequences: as a plain array.
            let m = Mirror(reflecting: v)
            if m.displayStyle == .optional { return m.children.first.flatMap { plist($0.value) } }
            if m.displayStyle == .collection || m.displayStyle == .set {
                let a = m.children.map(\.value), p = a.compactMap(plist); return p.count == a.count ? p : nil
            }
            if m.displayStyle == .dictionary {
                var out: [String: Any] = [:]
                for c in m.children {
                    let pair = Array(Mirror(reflecting: c.value).children)
                    guard pair.count == 2, let p = plist(pair[1].value) else { return nil }
                    out["\(pair[0].value)"] = p
                }
                return out
            }
            return nil
        }
    }
    static func isPlist(_ v: Any) -> Bool { PropertyListSerialization.propertyList(["v": v], isValidFor: .binary) }
}
