// Finds human voices (speech, laughter, shouting, crowds) in sound files with Apple's built-in
// sound classifier, so they can be cut out with the "cut" column in sources.tsv. No downloads needed.
//
//   swift media/find-voices.swift media/out/night/sound/*.m4a
//
// Prints "file<TAB>start<TAB>end<TAB>label<TAB>confidence" for each 1 s window that sounds like a
// person. Windows at 0.15 and above are worth cutting, padded by 2 s. Running water can score up
// to about 0.2 as "whispering", and some birds as "laughter" or "screaming", so listen when unsure.
import Foundation
import SoundAnalysis
import AVFoundation

let voice = ["speech", "conversation", "laugh", "shout", "yell", "whisper", "crowd", "babble", "chatter", "child", "baby", "cheer", "giggl", "screaming", "singing"]


final class Collector: NSObject, SNResultsObserving {
    let name: String
    init(_ n: String) { name = n }
    func request(_ request: SNRequest, didProduce result: SNResult) {
        guard let r = result as? SNClassificationResult else { return }
        var best: (String, Double) = ("", 0)
        for c in r.classifications where voice.contains(where: { c.identifier.contains($0) }) {
            if c.confidence > best.1 { best = (c.identifier, c.confidence) }
        }
        if best.1 >= 0.08 {
            let s = r.timeRange.start.seconds, e = s + r.timeRange.duration.seconds
            print(String(format: "%@\t%.1f\t%.1f\t%@\t%.2f", name, s, e, best.0, best.1))
        }
    }
    func request(_ request: SNRequest, didFailWithError error: Error) { FileHandle.standardError.write("\(name): \(error)\n".data(using: .utf8)!) }
}

for path in CommandLine.arguments.dropFirst() {
    let url = URL(fileURLWithPath: path)
    do {
        let analyzer = try SNAudioFileAnalyzer(url: url)
        let req = try SNClassifySoundRequest(classifierIdentifier: .version1)
        req.windowDuration = CMTime(seconds: 1.0, preferredTimescale: 48000)
        req.overlapFactor = 0.5
        let obs = Collector(url.lastPathComponent)
        try analyzer.add(req, withObserver: obs)
        analyzer.analyze()
        print("\(url.lastPathComponent)\tDONE")
    } catch { FileHandle.standardError.write("\(path): \(error)\n".data(using: .utf8)!) }
}
