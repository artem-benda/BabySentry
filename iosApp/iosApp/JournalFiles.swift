import UIKit
import PhotosUI
import UniformTypeIdentifiers

final class JournalFiles: NSObject, PHPickerViewControllerDelegate, UIDocumentPickerDelegate {
    static let shared = JournalFiles()
    private var temporary: URL?
    private var presenter: UIViewController? {
        var controller = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }.first { $0.isKeyWindow }?.rootViewController
        while let modal = controller?.presentedViewController { controller = modal }
        return controller
    }

    func pick() {
        var config = PHPickerConfiguration()
        config.filter = .images
        config.selectionLimit = 1
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = self
        presenter?.present(picker, animated: true)
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let item = results.first else {
            BedtimeNotifications.shared.bridge.picked(value: nil)
            return
        }
        item.itemProvider.loadObject(ofClass: UIImage.self) { value, _ in
            var encoded = ""
            if let image = value as? UIImage {
                let ratio = min(1, 1024 / max(image.size.width, image.size.height))
                let size = CGSize(width: image.size.width * ratio, height: image.size.height * ratio)
                let format = UIGraphicsImageRendererFormat()
                format.scale = 1
                let scaled = UIGraphicsImageRenderer(size: size, format: format).image { _ in
                    image.draw(in: CGRect(origin: .zero, size: size))
                }
                encoded = scaled.jpegData(compressionQuality: 0.82)?.base64EncodedString() ?? ""
            }
            DispatchQueue.main.async { BedtimeNotifications.shared.bridge.picked(value: encoded) }
        }
    }

    private var exportingBackup = false

    func chooseBackup() {
        let type = UTType(exportedAs: "com.bendaai.babysentry.backup", conformingTo: .json)
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [type], asCopy: false)
        picker.delegate = self
        presenter?.present(picker, animated: true)
    }

    func readBackup(_ url: URL) {
        guard url.isFileURL, url.pathExtension.lowercased() == "babysentry" else { return }
        let access = url.startAccessingSecurityScopedResource()
        DispatchQueue.global(qos: .userInitiated).async {
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            let copy = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
            var error: NSError?
            NSFileCoordinator().coordinate(readingItemAt: url, options: [], error: &error) { source in
                try? FileManager.default.copyItem(at: source, to: copy)
            }
            let path = error == nil && FileManager.default.fileExists(atPath: copy.path) ? copy.path : nil
            DispatchQueue.main.async {
                BedtimeNotifications.shared.bridge.receiveBackup(path: path)
            }
        }
    }

    func saveBackup(_ path: String) {
        exportingBackup = true
        guard let host = presenter else {
            finish(FamilyStorage.text("Save failed"))
            return
        }
        let picker = UIDocumentPickerViewController(forExporting: [URL(fileURLWithPath: path)], asCopy: true)
        picker.delegate = self
        host.present(picker, animated: true)
    }

    func save(_ name: String, _ base64: String) {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        do {
            guard let data = Data(base64Encoded: base64), let host = presenter else {
                finish(FamilyStorage.text("Save failed"))
                return
            }
            try data.write(to: url, options: [.atomic, .completeFileProtection])
            temporary = url
            let picker = UIDocumentPickerViewController(forExporting: [url], asCopy: true)
            picker.delegate = self
            host.present(picker, animated: true)
        } catch { finish(FamilyStorage.text("Save failed")) }
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        if exportingBackup || temporary != nil {
            finish(FamilyStorage.text("File saved"))
        } else if let url = urls.first {
            readBackup(url)
        }
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        if exportingBackup || temporary != nil { finish(FamilyStorage.text("Canceled")) }
    }

    private func finish(_ message: String) {
        if exportingBackup {
            exportingBackup = false
            BedtimeNotifications.shared.bridge.backupSaved(message: message)
            return
        }
        if let file = temporary { try? FileManager.default.removeItem(at: file) }
        temporary = nil
        BedtimeNotifications.shared.bridge.exported(message: message)
    }
}
