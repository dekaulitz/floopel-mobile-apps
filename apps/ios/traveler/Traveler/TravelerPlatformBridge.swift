import Foundation
import Security
import UIKit
import TravelerKit

final class TravelerPlatformBridge: NSObject, IosTravelerPlatform {
    let apiOrigin: String?
    let appVersion: String
    let publicWebOrigin: String
    let language: String
    private let keychainService: String
    weak var presenter: UIViewController?

    init(bundle: Bundle) {
        let origin = Self.httpsOrigin(bundle.object(forInfoDictionaryKey: "FloopelApiHost") as? String)
        self.apiOrigin = origin
        self.appVersion = bundle.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        self.publicWebOrigin = Self.httpsOrigin(bundle.object(forInfoDictionaryKey: "FloopelPublicWebHost") as? String) ?? ""
        let preferredLanguage = Locale.preferredLanguages.first?.lowercased() ?? ""
        self.language = preferredLanguage == "en" || preferredLanguage.hasPrefix("en-") ? "en" : "id"
        let bundleID = bundle.bundleIdentifier ?? ""
        self.keychainService = "\(bundleID).traveler.runtime.v1.\(origin ?? "")"
        super.init()
    }

    func readRecord(key: String) -> IosSecureRead {
        var query = recordQuery(key)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound {
            return IosSecureRead(value: nil, succeeded: true)
        }
        guard status == errSecSuccess, let data = result as? Data,
              let value = String(data: data, encoding: .utf8) else {
            return IosSecureRead(value: nil, succeeded: false)
        }
        return IosSecureRead(value: value, succeeded: true)
    }

    func writeRecord(key: String, value: String) -> Bool {
        let query = recordQuery(key)
        let data = Data(value.utf8)
        let change = [kSecValueData as String: data]
        let status = SecItemUpdate(query as CFDictionary, change as CFDictionary)
        if status == errSecSuccess { return true }
        guard status == errSecItemNotFound else { return false }

        var item = query
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        let inserted = SecItemAdd(item as CFDictionary, nil)
        if inserted == errSecDuplicateItem {
            return SecItemUpdate(query as CFDictionary, change as CFDictionary) == errSecSuccess
        }
        return inserted == errSecSuccess
    }

    func removeRecord(key: String) -> Bool {
        let status = SecItemDelete(recordQuery(key) as CFDictionary)
        return status == errSecSuccess || status == errSecItemNotFound
    }

    func share(text: String) {
        DispatchQueue.main.async { [weak self] in
            guard let presenter = self?.presenter, let view = presenter.viewIfLoaded,
                  view.window != nil, presenter.presentedViewController == nil else { return }
            let activity = UIActivityViewController(activityItems: [text], applicationActivities: nil)
            activity.popoverPresentationController?.sourceView = view
            activity.popoverPresentationController?.sourceRect = CGRect(
                x: view.bounds.midX, y: view.bounds.midY, width: 1, height: 1
            )
            presenter.present(activity, animated: true)
        }
    }

    private func recordQuery(_ key: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: key,
            kSecAttrSynchronizable as String: false
        ]
    }

    private static func httpsOrigin(_ value: String?) -> String? {
        guard let host = value?.lowercased(), !host.isEmpty, host.utf8.count <= 253 else { return nil }
        let labels = host.split(separator: ".", omittingEmptySubsequences: false)
        guard labels.count >= 2, labels.allSatisfy({ label in
            label.utf8.count <= 63 &&
                label.range(of: "\\A[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\z", options: .regularExpression) != nil
        }) else { return nil }
        return "https://\(host)"
    }
}
