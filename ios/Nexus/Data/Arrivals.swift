import Foundation

/// Les fichiers de TRANSFER, jusqu'à 1 Go. iOS les télécharge lui-même, dans une session à part de
/// l'app : l'arrivée continue quand on la quitte ou que l'iPhone se verrouille, et reprend après une
/// coupure. Un fichier complet est rangé tout de suite, même si sa page n'existe plus.
///
/// Une session de ce type suit les redirections sans rien demander. Le serveur n'en envoie jamais, et
/// il connaît déjà le jeton : il n'apprendrait rien de plus.
final class Arrivals: NSObject, URLSessionDownloadDelegate, @unchecked Sendable {

    static let shared = Arrivals()
    static let id = "com.nexus.mobile.arrivals"

    /// Le serveur a répondu autre chose que le fichier.
    struct Refused: Error {
        let status: Int
        let body: Data
    }

    /// Celui qui attend un fichier.
    private final class Wait: @unchecked Sendable {
        let moved: Flag
        let onProgress: @MainActor (Int, Int) -> Void
        var finish: CheckedContinuation<URL, Error>?
        /// Finie avant que quelqu'un n'attende : une page fermée aussitôt ouverte.
        var ended: Result<URL, Error>?
        var result: Result<URL, Error> = .failure(URLError(.badServerResponse))
        var got = 0
        var told = Date.distantPast

        init(_ moved: Flag, _ onProgress: @escaping @MainActor (Int, Int) -> Void) {
            self.moved = moved
            self.onProgress = onProgress
        }
    }

    /// Comme le serveur : 60 s sans un octet, puis on coupe et on reprend.
    private static let stallTicks = 6
    private static let tick = 10
    /// Autant de reprises de suite sans rien recevoir : on abandonne.
    private static let maxTries = 4
    private static let every = 0.05

    private let lock = NSLock()
    private var waits: [Int: Wait] = [:]
    private var settledOnce = false

    private lazy var session: URLSession = {
        let config = URLSessionConfiguration.background(withIdentifier: Self.id)
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        config.httpShouldSetCookies = false
        config.urlCache = nil
        config.timeoutIntervalForResource = 6 * 3600
        return URLSession(configuration: config, delegate: self, delegateQueue: nil)
    }()

    /// À chaque lancement : iOS rend alors les fichiers arrivés pendant que l'app était fermée.
    func open() { _ = lock.withLock { session } }

    /// Télécharge un fichier et le range sous ce nom ; répond où il est.
    func fetch(_ request: URLRequest, as name: String, onProgress: @escaping @MainActor (Int, Int) -> Void) async throws -> URL {
        var resume: Data?
        var tries = 0
        while true {
            let session = lock.withLock { self.session }
            // Avant de pouvoir être annulée : sa fin trouve toujours où se dire
            let moved = Flag(), wait = Wait(moved, onProgress)
            let task = resume.map { session.downloadTask(withResumeData: $0) } ?? session.downloadTask(with: request)
            // Relu si l'app a été fermée entre-temps
            task.taskDescription = name
            lock.withLock { waits[task.taskIdentifier] = wait }
            do {
                return try await withTaskCancellationHandler { try await follow(task, wait) } onCancel: { task.cancel() }
            } catch let cut as URLError {
                try Task.checkCancellation()
                tries = lock.withLock({ moved.on }) ? 0 : tries + 1
                guard tries < Self.maxTries else { throw cut }
                resume = cut.downloadTaskResumeData
                try await Task.sleep(for: .seconds(1 << tries))
            }
        }
    }

    /// Une session réveillée pour rendre ses fichiers : laisse le temps de les ranger, et à TRANSFER de
    /// demander le suivant.
    func settle() async {
        for _ in 0..<50 {
            if lock.withLock({ defer { settledOnce = false }; return settledOnce }) { return }
            try? await Task.sleep(for: .milliseconds(200))
        }
    }

    /// Cet essai a reçu quelque chose. Protégé par lock.
    private final class Flag: @unchecked Sendable { var on = false }

    private func follow(_ task: URLSessionDownloadTask, _ wait: Wait) async throws -> URL {
        // Compté en réveils, pas en heures : app suspendue, le temps ne prouve rien
        let watch = Task {
            var seen = -1, idle = 0
            while idle < Self.stallTicks {
                try await Task.sleep(for: .seconds(Self.tick))
                let got = lock.withLock { wait.got }
                idle = got == seen ? idle + 1 : 0
                seen = got
            }
            task.cancel { _ in }
        }
        defer { watch.cancel() }
        return try await withCheckedThrowingContinuation { finish in
            let ended = lock.withLock {
                wait.finish = finish
                return wait.ended
            }
            if let ended { finish.resume(with: ended) } else { task.resume() }
        }
    }

    // MARK: - Ce que dit iOS

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        let tell: (@MainActor (Int, Int) -> Void)? = lock.withLock {
            guard let wait = waits[downloadTask.taskIdentifier] else { return nil }
            wait.got = Int(totalBytesWritten)
            wait.moved.on = true
            guard wait.told.timeIntervalSinceNow < -Self.every else { return nil }
            wait.told = .now
            return wait.onProgress
        }
        if let tell { Task { @MainActor in tell(Int(totalBytesWritten), Int(totalBytesExpectedToWrite)) } }
    }

    /// Le fichier disparaît au retour de cet appel : il est rangé ici.
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 0
        let result = Result {
            guard (200..<300).contains(status) else { throw Refused(status: status, body: (try? Data(contentsOf: location)) ?? Data()) }
            return try Downloads.keep(location, as: downloadTask.taskDescription ?? "")
        }
        lock.withLock { waits[downloadTask.taskIdentifier]?.result = result }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let end: (CheckedContinuation<URL, Error>, Result<URL, Error>)? = lock.withLock {
            guard let wait = waits.removeValue(forKey: task.taskIdentifier) else { return nil }
            let result = error.map { .failure($0) } ?? wait.result
            guard let finish = wait.finish else {
                wait.ended = result
                return nil
            }
            return (finish, result)
        }
        if let end { end.0.resume(with: end.1) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) { lock.withLock { settledOnce = true } }
}
