import Foundation
import Security

enum ConversionProblem: Error {
    case timeout, server, busy, noPerson, connection, invalidImage, configuration

    var message: String {
        switch self {
        case .timeout: "conversion_timeout"
        case .server: "conversion_server"
        case .busy: "conversion_busy"
        case .noPerson: "conversion_no_person"
        case .connection: Resources.localServer ? "conversion_lan" : "conversion_connection"
        case .invalidImage: "conversion_image"
        case .configuration: "conversion_config"
        }
    }
}

/// Sends the photo to the paired server and returns the drawing as PNG data.
final class ServerConverter: NSObject, URLSessionDelegate {
    static let shared = ServerConverter()
    private static let timeout: TimeInterval = 120
    private static let maxResponseBytes = 16 * 1024 * 1024

    private let endpoint: URL?
    private let fallback: URL?
    private let anchor: SecCertificate?
    private let token: String?
    private lazy var session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = Self.timeout
        configuration.timeoutIntervalForResource = Self.timeout
        return URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
    }()

    private override init() {
        let pairing = Resources.connection
        let url = pairing.flatMap { URLComponents(string: $0.endpoint) }
        endpoint = url?.scheme == "https" && url?.user == nil ? url?.url : nil
        // Some Wi-Fi access points do not resolve multicast DNS names.
        fallback = pairing?.fallbackIp.flatMap { address in
            var direct = url
            direct?.host = address
            return direct?.url
        }
        token = pairing?.token
        anchor = pairing.flatMap { Data(base64Encoded: $0.publicCa) }.flatMap { SecCertificateCreateWithData(nil, $0 as CFData) }
    }

    func convert(jpeg: Data) async throws -> Data {
        guard let endpoint, anchor != nil else { throw ConversionProblem.configuration }
        let deadline = Date().addingTimeInterval(Self.timeout)
        do {
            return try await post(jpeg, to: endpoint, until: deadline)
        } catch let error as URLError where error.code != .timedOut && !Task.isCancelled {
            guard let fallback, fallback != endpoint else { throw ConversionProblem.connection }
            do {
                return try await post(jpeg, to: fallback, until: deadline)
            } catch let error as URLError {
                throw problem(error)
            }
        } catch let error as URLError {
            throw problem(error)
        }
    }

    /// A rejected certificate also arrives as a cancelled request.
    private func problem(_ error: URLError) -> Error {
        if Task.isCancelled { return CancellationError() }
        return error.code == .timedOut ? ConversionProblem.timeout : ConversionProblem.connection
    }

    private func post(_ jpeg: Data, to url: URL, until deadline: Date) async throws -> Data {
        let boundary = "boyama-" + UUID().uuidString
        var body = Data()
        func part(_ header: String, _ content: Data) {
            body.append(Data("--\(boundary)\r\n\(header)\r\n\r\n".utf8))
            body.append(content)
            body.append(Data("\r\n".utf8))
        }
        part("Content-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg", jpeg)
        part("Content-Disposition: form-data; name=\"prompt\"", Data(t("cartoon_prompt").utf8))
        body.append(Data("--\(boundary)--\r\n".utf8))

        var request = URLRequest(url: url, timeoutInterval: max(1, deadline.timeIntervalSinceNow))
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        request.setValue("image/png, image/jpeg, image/webp", forHTTPHeaderField: "Accept")
        if let token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        let (data, response) = try await session.upload(for: request, from: body)
        switch (response as? HTTPURLResponse)?.statusCode ?? 0 {
        case 200..<300:
            guard data.count <= Self.maxResponseBytes else { throw ConversionProblem.invalidImage }
            return data
        case 408, 504: throw ConversionProblem.timeout
        case 422: throw ConversionProblem.noPerson
        case 429: throw ConversionProblem.busy
        default: throw ConversionProblem.server
        }
    }

    /// Trusts only the certificate authority paired at build time, for the paired server name.
    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge) async
        -> (URLSession.AuthChallengeDisposition, URLCredential?) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              let trust = challenge.protectionSpace.serverTrust, let anchor, let host = endpoint?.host else {
            return (.performDefaultHandling, nil)
        }
        SecTrustSetPolicies(trust, SecPolicyCreateSSL(true, host as CFString))
        SecTrustSetAnchorCertificates(trust, [anchor] as CFArray)
        SecTrustSetAnchorCertificatesOnly(trust, true)
        return SecTrustEvaluateWithError(trust, nil)
            ? (.useCredential, URLCredential(trust: trust)) : (.cancelAuthenticationChallenge, nil)
    }
}
