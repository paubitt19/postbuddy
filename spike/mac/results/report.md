# Mac-Spike: Bericht

## System
```
ProductName:		macOS
ProductVersion:		15.8.2
BuildVersion:		24H232
Apple M1 (Virtual)
RAM: 7 GB
keine GPU-Angaben
```

## Embedder (ONNX Runtime, CPU und Core ML)
```json
{"ok":true,"ort_version":"1.32.0","mobile_facenet":{"CPU":{"cosine_vs_tflite":0.9999999970651515,"avg_ms":"70.66"},"CoreML":{"cosine_vs_tflite":1.0000000063816878,"avg_ms":"52.18"}},"mobilenet_v3_large_embedder":{"CPU":{"cosine_vs_tflite":0.9999999978568773,"avg_ms":"19.84"},"CoreML":{"cosine_vs_tflite":0.9999999969417748,"avg_ms":"26.56"}}}
```
- Laufzeit gesamt: 5.48 s
- Max. Arbeitsspeicher (RSS): 234 MB
- Peak memory footprint: 93 MB

## Gemma 4 E2B, Backend CPU
```json
{"ok":true,"backend":"CPU","load_ms":6605,"first_eval_ms":41482,"second_eval_ms":23455,"text_ms":6462,"scores":{"aesthetic":7.0,"composition":8.0,"light":8.0,"moment":9.0,"hook":9.0},"subject_de":"Fußballspieler in Aktion auf dem Rasen","caption_en":"Pure passion on the pitch. Moments like these are everything. ⚽","hashtags":["soccerlife","footballmoments","matchday","sportsphotography"],"text_reply":"{\n\"caption\":\n\"Pure skill! 🔥 That kick is everything. ⚽️ #SoccerLife #GoalMachine #Football\"\n}"}
```
- Laufzeit gesamt: 78.53 s
- Max. Arbeitsspeicher (RSS): 3021 MB
- Peak memory footprint: 1251 MB

## Gemma 4 E2B, Backend GPU
```json
{"ok":true,"backend":"GPU","load_ms":11600,"first_eval_ms":16619,"second_eval_ms":10737,"text_ms":3433,"scores":{"aesthetic":7.0,"composition":8.0,"light":8.0,"moment":9.0,"hook":9.0},"subject_de":": Fußballspieler in Aktion während eines Spiels","caption_en":"Pure energy on the pitch today. Love seeing this kind of dedication. ⚽️","hashtags":["footballphotography","soccerlife","matchday","sportsmotivation","kicking"],"text_reply":"{\n\"caption\":\n\"Pure power! 🔥 That kick is everything. ⚽️ #Soccer #Football #Goal #MatchDay\"\n}"}
```
- Laufzeit gesamt: 43.43 s
- Max. Arbeitsspeicher (RSS): 2139 MB
- Peak memory footprint: 1344 MB

## Apple Vision und ImageIO
```json
2026-12-07 20:27:12.096 swift-frontend[4710:18147] FBBA: creating VNFaceBBoxAligner from VNFaceDetectorRevision2: VNFaceDetectorRevision2
IOServiceMatchingfailed for: AppleM2ScalerParavirtDriver
{"decode_ms":48.135874999999999,"decoded_px":"800x640","faces":[],"file":"nofaces.png","original_px":"800x640","type":"public.png","vision_ms":839.92224999999996}
{"decode_ms":1241.4834169999999,"decoded_px":"548x342","faces":[{"box":[0.41699999999999998,0.61799999999999999,0.058999999999999997,0.094],"confidence":1,"face_px":32,"left_eye_open":0.14099999999999999,"pitch":null,"right_eye_open":0.17899999999999999,"roll":0,"yaw":0}],"file":"people.heic","original_px":"548x342","type":"public.heic","vision_ms":550.018417}
{"decode_ms":6.1012079999999997,"decoded_px":"548x342","faces":[{"box":[0.41499999999999998,0.61499999999999999,0.062,0.099000000000000005],"confidence":1,"face_px":33,"left_eye_open":0.153,"pitch":null,"right_eye_open":0.21099999999999999,"roll":0,"yaw":0}],"file":"people.jpg","original_px":"548x342","type":"public.jpeg","vision_ms":233.752666}
```
