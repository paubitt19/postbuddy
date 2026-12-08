// PostBuddy Mac: Gesichtserkennung mit Apple Vision (Ersatz für ML Kit auf Android).
//
// Läuft als Hilfsprozess: liest pro Zeile einen Bildpfad (bereits verkleinertes,
// aufrecht gedrehtes JPEG) und schreibt pro Zeile eine JSON-Antwort. Koordinaten in
// Pixeln, Ursprung oben links. Augen-Offenheit = Höhe/Breite der Augenkontur.

import Foundation
import ImageIO
import Vision

setvbuf(stdout, nil, _IOLBF, 0)

func openness(_ region: VNFaceLandmarkRegion2D?) -> Double? {
    guard let pts = region?.normalizedPoints, pts.count >= 4 else { return nil }
    let xs = pts.map { Double($0.x) }, ys = pts.map { Double($0.y) }
    let w = xs.max()! - xs.min()!, h = ys.max()! - ys.min()!
    return w > 0 ? h / w : nil
}

func degrees(_ n: NSNumber?) -> Double? { n.map { $0.doubleValue * 180 / .pi } }

func center(_ region: VNFaceLandmarkRegion2D?, _ size: CGSize) -> [Double]? {
    guard let pts = region?.pointsInImage(imageSize: size), !pts.isEmpty else { return nil }
    let x = pts.map { Double($0.x) }.reduce(0, +) / Double(pts.count)
    let y = pts.map { Double($0.y) }.reduce(0, +) / Double(pts.count)
    return [x, Double(size.height) - y]
}

func mouthCorners(_ region: VNFaceLandmarkRegion2D?, _ size: CGSize) -> ([Double], [Double])? {
    guard let pts = region?.pointsInImage(imageSize: size), pts.count >= 2 else { return nil }
    let l = pts.min { $0.x < $1.x }!, r = pts.max { $0.x < $1.x }!
    return ([Double(l.x), Double(size.height) - Double(l.y)], [Double(r.x), Double(size.height) - Double(r.y)])
}

func answer(_ obj: [String: Any]) {
    let data = try! JSONSerialization.data(withJSONObject: obj)
    print(String(data: data, encoding: .utf8)!)
}

while let line = readLine() {
    let path = line.trimmingCharacters(in: .whitespacesAndNewlines)
    if path.isEmpty { continue }
    guard let src = CGImageSourceCreateWithURL(URL(fileURLWithPath: path) as CFURL, nil),
          let img = CGImageSourceCreateImageAtIndex(src, 0, nil) else {
        answer(["error": "cannot open"]); continue
    }
    let size = CGSize(width: img.width, height: img.height)
    // Gesichter mit Revision 3: Kopfdrehung (yaw) und -neigung (pitch) stufenlos statt in 45°-Schritten.
    let rects = VNDetectFaceRectanglesRequest()
    rects.revision = VNDetectFaceRectanglesRequestRevision3
    let request = VNDetectFaceLandmarksRequest()
    do {
        let handler = VNImageRequestHandler(cgImage: img, options: [:])
        try handler.perform([rects])
        let found = rects.results ?? []
        request.inputFaceObservations = found
        if !found.isEmpty { try handler.perform([request]) }
        var faces: [[String: Any]] = []
        let marked = request.results ?? []
        for (i, f) in marked.enumerated() {
            let pose: VNFaceObservation = i < found.count ? found[i] : f
            let b = f.boundingBox
            var face: [String: Any] = [
                "x": Double(b.minX * size.width),
                "y": Double((1 - b.maxY) * size.height),
                "w": Double(b.width * size.width),
                "h": Double(b.height * size.height),
                "confidence": Double(f.confidence),
            ]
            if let v = degrees(pose.yaw ?? f.yaw) { face["yaw"] = v }
            if let v = degrees(pose.pitch ?? f.pitch) { face["pitch"] = v }
            if let v = degrees(pose.roll ?? f.roll) { face["roll"] = v }
            if let lm = f.landmarks {
                if let v = openness(lm.leftEye) { face["leftOpen"] = v }
                if let v = openness(lm.rightEye) { face["rightOpen"] = v }
                if let v = center(lm.leftPupil ?? lm.leftEye, size) { face["leftEye"] = v }
                if let v = center(lm.rightPupil ?? lm.rightEye, size) { face["rightEye"] = v }
                if let (l, r) = mouthCorners(lm.outerLips, size) { face["mouthLeft"] = l; face["mouthRight"] = r }
            }
            faces.append(face)
        }
        answer(["faces": faces])
    } catch {
        answer(["error": "\(error)"])
    }
}
