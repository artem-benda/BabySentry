import UIKit
import PhotosUI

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
        finish(FamilyStorage.text("File saved"))
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        finish(FamilyStorage.text("Canceled"))
    }

    private func finish(_ message: String) {
        if let file = temporary { try? FileManager.default.removeItem(at: file) }
        temporary = nil
        BedtimeNotifications.shared.bridge.exported(message: message)
    }
}
