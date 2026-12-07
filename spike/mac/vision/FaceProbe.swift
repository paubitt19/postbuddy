// Etappe 0 der Mac-Version: Ersatz für ML Kit (Gesichter) und BitmapFactory (HEIC).
//
//   swift FaceProbe.swift <bild> [<bild> ...]
//
// Pro Bild: Dekodieren über Apple ImageIO (JPEG, HEIC, RAW, inkl. EXIF-Drehung),
// danach Apple Vision: Gesichter mit Landmarken und Kopfwinkeln. Als Ersatz für die
// Augen-offen-Wahrscheinlichkeit von ML Kit wird je Auge das Verhältnis Höhe/Breite
// der Augenkontur ausgegeben (offen ≈ 0,25–0,4, geschlossen ≈ < 0,12; Schwellen
// werden später an echten Fotos kalibriert). Ausgabe: eine JSON-Zeile pro Bild.

import Foundation
import ImageIO
import Vision

func ms(_ start: DispatchTime) -> Double {
    Double(DispatchTime.now().uptimeNanoseconds - start.uptimeNanoseconds) / 1e6
}

func openness(_ region: VNFaceLandmarkRegion2D?) -> Double? {
    guard let pts = region?.normalizedPoints, pts.count >= 4 else { return nil }
    let xs = pts.map { Double($0.x) }, ys = pts.map { Double($0.y) }
    let w = xs.max()! - xs.min()!, h = ys.max()! - ys.min()!
    return w > 0 ? (h / w * 1000).rounded() / 1000 : nil
}

func degrees(_ n: NSNumber?) -> Double? {
    guard let n else { return nil }
    return (n.doubleValue * 180 / .pi * 10).rounded() / 10
}

for path in CommandLine.arguments.dropFirst() {
    var out: [String: Any] = ["file": (path as NSString).lastPathComponent]
    let t0 = DispatchTime.now()
    guard let src = CGImageSourceCreateWithURL(URL(fileURLWithPath: path) as CFURL, nil),
          let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any] else {
        out["error"] = "cannot open"
        print(String(data: try! JSONSerialization.data(withJSONObject: out), encoding: .utf8)!)
        continue
    }
    // Wie die Android-App: auf ca. 1024 px verkleinert laden, EXIF-Drehung angewendet.
    let opts: [CFString: Any] = [
        kCGImageSourceCreateThumbnailFromImageAlways: true,
        kCGImageSourceCreateThumbnailWithTransform: true,
        kCGImageSourceThumbnailMaxPixelSize: 1024,
    ]
    guard let img = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else {
        out["error"] = "cannot decode"
        print(String(data: try! JSONSerialization.data(withJSONObject: out), encoding: .utf8)!)
        continue
    }
    out["type"] = CGImageSourceGetType(src) as String? ?? "?"
    out["original_px"] = "\(props[kCGImagePropertyPixelWidth] ?? "?")x\(props[kCGImagePropertyPixelHeight] ?? "?")"
    out["decoded_px"] = "\(img.width)x\(img.height)"
    out["decode_ms"] = ms(t0)
    if let exif = props[kCGImagePropertyExifDictionary] as? [CFString: Any] {
        out["exif_date"] = exif[kCGImagePropertyExifDateTimeOriginal] ?? NSNull()
    }

    let t1 = DispatchTime.now()
    let request = VNDetectFaceLandmarksRequest()
    do {
        try VNImageRequestHandler(cgImage: img, options: [:]).perform([request])
        let faces = (request.results ?? []).map { f -> [String: Any] in
            let b = f.boundingBox
            return [
                "box": [b.minX, b.minY, b.width, b.height].map { ($0 * 1000).rounded() / 1000 },
                "confidence": f.confidence,
                "roll": degrees(f.roll) ?? NSNull(),
                "yaw": degrees(f.yaw) ?? NSNull(),
                "pitch": degrees(f.pitch) ?? NSNull(),
                "left_eye_open": openness(f.landmarks?.leftEye) ?? NSNull(),
                "right_eye_open": openness(f.landmarks?.rightEye) ?? NSNull(),
                "face_px": Int(b.width * Double(img.width)),
            ]
        }
        out["faces"] = faces
        out["vision_ms"] = ms(t1)
    } catch {
        out["error"] = "\(error)"
    }
    print(String(data: try! JSONSerialization.data(withJSONObject: out, options: [.sortedKeys]), encoding: .utf8)!)
}
