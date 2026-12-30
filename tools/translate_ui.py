import json, os, sys
os.environ["HF_HUB_DISABLE_XET"] = "1"
import ctranslate2, sentencepiece
from huggingface_hub import snapshot_download
model = snapshot_download("michaelfeil/ct2fast-m2m100_418M", allow_patterns=["*.json","*.bin","*.model","*.txt"])
sp = sentencepiece.SentencePieceProcessor(model_file=model+"/sentencepiece.bpe.model")
translator = ctranslate2.Translator(model, device="cpu", compute_type="int8", intra_threads=4)
lang = sys.argv[1]
texts = json.load(open("tools/ui-source.json"))
tokens = [["__en__"] + sp.encode(t, out_type=str) + ["</s>"] for t in texts]
output = [""]*len(tokens)
order = sorted(range(len(tokens)),key=lambda i:len(tokens[i]))
for offset in range(0,len(order),48):
    ids = order[offset:offset+48]
    results = translator.translate_batch([tokens[i] for i in ids], target_prefix=[["__"+lang+"__"]]*len(ids), beam_size=3, no_repeat_ngram_size=3, max_decoding_length=max(15,3*len(tokens[ids[-1]])))
    for i,r in zip(ids,results):
        output[i]=sp.decode(r.hypotheses[0][1:]).strip()
def write(code,ls):
    for i in range(0,len(ls),24):
        print("UIROW",code,i,json.dumps(ls[i:i+24],ensure_ascii=False))
write(lang,output)
if lang=="zh":
    from opencc import OpenCC
    conv=OpenCC("s2twp")
    write("tw",[conv.convert(v) for v in output])
