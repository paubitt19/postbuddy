"""Compare TFLite reference outputs with the converted ONNX models.

Usage: python3 -I compare.py <model_dir> <out_json>
Feeds 20 inputs per model (seeded random images in the model's value range)
through both runtimes and reports cosine similarity and max abs difference.
Also writes one fixed input + expected output per model for the JVM check.
"""
import json
import sys

import numpy as np
import onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter

model_dir, out_path = sys.argv[1], sys.argv[2]
report = {}
for name in ["mobile_facenet", "mobilenet_v3_large_embedder"]:
    interp = Interpreter(model_path=f"{model_dir}/{name}.tflite")
    interp.allocate_tensors()
    ins = interp.get_input_details()
    inp = ins[0]
    outs = interp.get_output_details()
    sess = ort.InferenceSession(f"{model_dir}/{name}.onnx", providers=["CPUExecutionProvider"])
    o_ins = sess.get_inputs()
    rng = np.random.default_rng(7)
    cosines, maxdiffs = [], []
    fixed = None
    for i in range(20):
        shape = inp["shape"]
        xs = [rng.uniform(-1.0, 1.0, size=d["shape"]).astype(np.float32) for d in ins]
        for d, x in zip(ins, xs):
            interp.set_tensor(d["index"], x)
        interp.invoke()
        ref = interp.get_tensor(outs[0]["index"]).astype(np.float32).ravel()
        got = sess.run(None, {o.name: x for o, x in zip(o_ins, xs)})[0].astype(np.float32).ravel()
        cos = float(np.dot(ref, got) / (np.linalg.norm(ref) * np.linalg.norm(got)))
        cosines.append(cos)
        maxdiffs.append(float(np.max(np.abs(ref - got))))
        if i == 0:
            fixed = {"inputs": {o.name: x.ravel().tolist() for o, x in zip(o_ins, xs)},
                     "shapes": {o.name: [int(v) for v in d["shape"]] for o, d in zip(o_ins, ins)},
                     "expected": ref.tolist()}
    report[name] = {
        "inputs": [{"name": d["name"], "shape": [int(v) for v in d["shape"]]} for d in ins],
        "outputs": [{"shape": [int(s) for s in o["shape"]]} for o in outs],
        "min_cosine": min(cosines),
        "max_abs_diff": max(maxdiffs),
    }
    with open(f"{model_dir}/{name}.fixture.json", "w") as f:
        json.dump(fixed, f)
with open(out_path, "w") as f:
    json.dump(report, f, indent=2)
print(json.dumps(report, indent=2))
