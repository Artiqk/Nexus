import Foundation

/// Les tailles que l'agent accepte de lire, et l'app d'afficher.
enum Limits {
    static let kb = 1024
    static let mb = 1024 * 1024
    static let gb = 1024 * 1024 * 1024
    /// Un fichier de TRANSFER. Un agent d'avant 1.3.0 refuse au-delà de 100 Mo (FILE_TOO_BIG).
    static let download = gb
    static let imagePreview = 10 * mb
    static let textPreview = mb
}

/// Un fichier ou un dossier du PC, comme file_list ou file_search le donne.
struct RemoteFile: Equatable {
    enum Kind: String { case folder, text, image, other }

    let name: String
    let kind: Kind
    /// -1 si inconnue.
    let size: Int
    let modified: Int
    /// Ce que contient un dossier ; -1 si inconnu.
    let items: Int
    /// Son chemin complet : seule une recherche le donne.
    let path: String

    init(_ json: Json) {
        name = json.text("name") ?? ""
        kind = Kind(rawValue: json.text("kind") ?? "") ?? .other
        size = json.int("size") ?? -1
        modified = json.int("modified") ?? 0
        items = json.int("items") ?? -1
        path = json.text("path") ?? name
    }

    /// Trop gros pour TRANSFER ; il reste ouvrable, renommable, supprimable.
    var isTooBig: Bool { size > Limits.download }

    static func total(_ files: [RemoteFile]) -> Int { files.reduce(0) { $0 + max(0, $1.size) } }

    // MARK: - Le type, d'après le nom

    private static func fileExtension(_ name: String) -> String {
        guard let dot = name.lastIndex(of: "."), dot > name.startIndex else { return "" }
        return String(name[name.index(after: dot)...])
    }

    /// « PDF », « JPEG » : quatre lettres au plus ; « ? » sans extension.
    static func shortType(_ name: String) -> String {
        let ext = fileExtension(name)
        return ext.isEmpty ? "?" : String(ext.uppercased().prefix(4))
    }

    /// « JPEG image », « Text document ».
    var type: String {
        if kind == .folder { return "Folder" }
        let ext = Self.fileExtension(name)
        if let known = Self.types[ext.lowercased()] { return known }
        switch kind {
        case .image: return ext.uppercased() + " image"
        case .text: return ext.isEmpty ? "Text" : ext.uppercased() + " text"
        default: return ext.isEmpty ? "File" : ext.uppercased() + " file"
        }
    }

    private static let types = [
        "txt": "Text document", "md": "Markdown text", "log": "Log file", "csv": "CSV table", "json": "JSON data", "pdf": "PDF document",
        "doc": "Word document", "docx": "Word document", "xls": "Excel sheet", "xlsx": "Excel sheet", "ppt": "PowerPoint deck", "pptx": "PowerPoint deck",
        "zip": "ZIP archive", "rar": "RAR archive", "7z": "7-Zip archive", "exe": "Program", "msi": "Installer", "jpg": "JPEG image", "jpeg": "JPEG image",
        "mp3": "MP3 audio", "wav": "WAV audio", "mp4": "MP4 video", "mkv": "MKV video",
    ]
}

/// Les chemins du PC, relatifs au dossier de l'utilisateur (« » : lui-même).
enum PcPath {
    static let separator = "\\"
    static let home = "~"

    /// Un dossier du path tag ; target : celui qu'un toucher ouvre, nil pour le dossier affiché.
    struct Crumb: Equatable {
        let label: String
        let target: String?
    }

    /// Les deux derniers dossiers au plus ; « … » ouvre celui d'avant.
    static func crumbs(_ folder: String) -> [Crumb] {
        if folder.isEmpty { return [Crumb(label: home, target: nil)] }
        let parts = folder.components(separatedBy: separator)
        func upTo(_ count: Int) -> String { parts.prefix(count).joined(separator: separator) }
        let first = max(0, parts.count - 2)
        var list = [Crumb(label: home, target: "")]
        if first > 0 { list.append(Crumb(label: "…", target: upTo(first))) }
        for i in first..<parts.count { list.append(Crumb(label: parts[i], target: i == parts.count - 1 ? nil : upTo(i + 1))) }
        return list
    }

    /// « ~ », « ~\Documents », « ~\…\Photos\2026 ».
    static func shown(_ folder: String) -> String { crumbs(folder).map(\.label).joined(separator: separator) }

    static func parent(_ path: String) -> String {
        path.range(of: separator, options: .backwards).map { String(path[..<$0.lowerBound]) } ?? ""
    }

    static func join(_ folder: String, _ name: String) -> String { folder.isEmpty ? name : folder + separator + name }

    /// Le paramètre « path » de la commande, sous le nom que lui donne le catalogue.
    @MainActor
    static func parameter(_ cmdId: String, _ path: String) -> Json {
        path.isEmpty ? [:] : [Session.shared.catalogue?.command(cmdId)?.parameter(.path)?.name ?? "path": path]
    }
}
