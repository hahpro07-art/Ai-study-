import json, os, sys
os.environ["HF_HUB_DISABLE_XET"] = "1"
import ctranslate2, sentencepiece
from huggingface_hub import snapshot_download
model = snapshot_download("michaelfeil/ct2fast-m2m100_418M", allow_patterns=["*.json", "*.bin", "*.model", "*.txt"])
print(os.listdir(model))
sp = sentencepiece.SentencePieceProcessor(model_file=model+"/sentencepiece.bpe.model")
translator = ctranslate2.Translator(model, device="cpu", compute_type="int8", intra_threads=4)
lang = sys.argv[1]
texts = ["Sign in with Google", "Unable to save your changes.", "Check your connection and try again."]
tokens = [["__en__"] + sp.encode(t, out_type=str) + ["</s>"] for t in texts]
results = translator.translate_batch(tokens, target_prefix=[["__"+lang+"__"]]*len(tokens), beam_size=2)
for r in results:
    print(sp.decode(r.hypotheses[0][1:]))
