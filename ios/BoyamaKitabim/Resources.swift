import Foundation

/// Texts, palette names and the server pairing come from the Android project at build time.
enum Resources {
    static let strings: [String: String] = load("strings") ?? [:]
    static let palette: [String] = load("palette") ?? []
    static let catalog: [ColoringTemplate] = load("catalog") ?? []
    static let connection: Connection? = load("connection")
    static let localServer = connection?.fallbackIp != nil

    static func url(_ name: String, _ type: String, in folder: String? = nil) -> URL? {
        Bundle.main.url(forResource: name, withExtension: type, subdirectory: folder)
    }

    private static func load<T: Decodable>(_ name: String) -> T? {
        guard let file = url(name, "json"), let data = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }
}

struct Connection: Decodable {
    let endpoint: String
    /// Present only for a server on the home network.
    let fallbackIp: String?
    let publicCa: String
    let token: String?
}

func t(_ key: String) -> String { Resources.strings[key] ?? key }
