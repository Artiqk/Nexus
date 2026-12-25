import ImageIO
import Photos
import UIKit

/// Où arrivent les fichiers venus du PC : le dossier Nexus de l'app Fichiers (TRANSFER), ou les
/// photos de l'iPhone (une capture d'écran).
enum Downloads {

    /// Le dossier, tel que l'app l'affiche.
    static let place = "Files/Nexus"
    /// Plus aucun nom libre après tant d'essais « nom (n).ext » : on abandonne.
    private static let maxCopies = 999
    /// Côté le plus long d'une image ouverte : au-delà, elle est réduite à la lecture.
    private static let imageMaxSide = 2048

    /// Vrai s'il reste assez de place sur l'iPhone. Vrai aussi si iOS ne le dit pas.
    static func hasRoom(_ size: Int) -> Bool {
        let free = try? URL.documentsDirectory.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]).volumeAvailableCapacityForImportantUsage
        guard let free, free > 0 else { return true }
        return free > Int64(size)
    }

    /// Range un fichier reçu, sans jamais en écraser un autre.
    @discardableResult
    static func keep(_ file: URL, as name: String, in folder: URL = .documentsDirectory) throws -> URL {
        let target = try free(folder, safeName(name))
        try FileManager.default.moveItem(at: file, to: target)
        return target
    }

    /// Le seul nom du fichier : aucun dossier, aucun caractère de contrôle. L'app Fichiers ne montre
    /// pas un nom qui commence par un point : « .env » devient « _.env », comme sur Android.
    static func safeName(_ name: String) -> String {
        let last = name.components(separatedBy: CharacterSet(charactersIn: "/\\")).last ?? ""
        let clean = String(String.UnicodeScalarView(last.unicodeScalars.filter { $0.value > 0x1F })).trimmingCharacters(in: .whitespaces)
        if ["", ".", ".."].contains(clean) { return "file" }
        return clean.hasPrefix(".") ? "_" + clean : clean
    }

    /// « photo.jpg », sinon « photo (1).jpg », « photo (2).jpg »…
    private static func free(_ folder: URL, _ name: String) throws -> URL {
        var file = folder.appending(path: name, directoryHint: .notDirectory)
        let dot = name.lastIndex(of: ".").flatMap { $0 > name.startIndex ? $0 : nil } ?? name.endIndex
        var n = 1
        while FileManager.default.fileExists(atPath: file.path(percentEncoded: false)) {
            guard n <= maxCopies else { throw CocoaError(.fileWriteFileExists) }
            file = folder.appending(path: "\(name[..<dot]) (\(n))\(name[dot...])", directoryHint: .notDirectory)
            n += 1
        }
        return file
    }

    /// Une image reçue, réduite si elle est très grande ; nil si elle est illisible.
    static func image(_ file: URL) -> UIImage? {
        let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                                        kCGImageSourceShouldCacheImmediately: true, kCGImageSourceThumbnailMaxPixelSize: imageMaxSide]
        guard let source = CGImageSourceCreateWithURL(file as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: image)
    }

    /// Ajoute une image aux photos, telle que le PC l'a envoyée. iOS demande l'autorisation la première fois.
    static func toPhotos(_ data: Data) async -> Bool {
        guard await PHPhotoLibrary.requestAuthorization(for: .addOnly) == .authorized else {
            await Router.shared.notify("Allow Nexus to add photos in the iPhone settings.")
            return false
        }
        do {
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetCreationRequest.forAsset().addResource(with: .photo, data: data, options: nil)
            }
            return true
        } catch {
            await Router.shared.notify("Could not save the image.")
            return false
        }
    }
}
