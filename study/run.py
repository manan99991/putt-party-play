"""One small model, 72 sentences: which steps or tools does it pick? Scored with the same key as the rules."""
import sys, time, os, json, resource
from llama_cpp import Llama, LlamaGrammar
import score
path, name = sys.argv[1], sys.argv[2]
items = [l.rstrip('\n').split('|') for l in open('steps.txt')] + [l.rstrip('\n').split('|') for l in open('tools.txt')]
ids = [i[0] for i in items]
lines = '\n'.join(f"{i[0]}: takes {i[1].lower()}. {i[2]}" if len(i) == 3 else f"{i[0]}: {i[1]}" for i in items)
SYSTEM = ("You turn a request into the steps of a phone app. Answer only with ids from the list, in order, joined by +. Use as few as the request needs. "
          "What the person says not to do is left out. Requests come in any language. If nothing fits, answer none.\n\nIds:\n" + lines)
# None of these are in the 72.
SHOTS = [("shrink my photo and email it", "shrinkImage+email"), ("make my video silent", "videoMute"), ("read this pdf and sum it up in english", "pdfText+summarize+translate"),
         ("convierte mi nota de voz en texto", "speechText"), ("don't crop it, just hide the faces in this photo", "hideSensitive"), ("order me a pizza", "none")]
# Qwen3 writes an empty thinking tag first when it's told not to think; without room for it every answer started wrong.
lead = '"<think>\\n\\n</think>\\n\\n" ' if 'qwen3' in sys.argv[2].lower() else ''
g = LlamaGrammar.from_string('root ::= ' + lead + 'id ("+" id){0,4}\nid ::= ' + ' | '.join(json.dumps(i) for i in ids), verbose=False)
t0 = time.time(); m = Llama(path, n_ctx=8192, n_threads=int(os.environ.get('THREADS', os.cpu_count())), verbose=False, seed=1); load = time.time() - t0
base = [{"role": "system", "content": SYSTEM}]
for q, a in SHOTS: base += [{"role": "user", "content": q}, {"role": "assistant", "content": a}]
sam = [l.rstrip('\n').split('\t') for l in open('sample.tsv')]; out = []; ts = []
def ask(q):
    kw = dict(messages=base + [{"role": "user", "content": q + (" /no_think" if "qwen3" in name.lower() else "")}], grammar=g, temperature=0, max_tokens=60)
    return m.create_chat_completion(**kw)["choices"][0]["message"]["content"].split("</think>")[-1].strip()
t = time.time(); ask("make my photo smaller"); first = time.time() - t          # the list of steps is read once and kept
for i, q in sam:
    t = time.time()
    try: a = ask(q)
    except Exception as e: a = "error"; print("error", i, str(e)[:120])
    ts.append(time.time() - t); out.append(f"SC\t{i}\t?\t{a}\t0")
open('out.tsv', 'w').write('\n'.join(out) + '\n')
all_, e, ne, o, no, ok = score.score('out.tsv', 2); r = score.score('rules.tsv', 2); ts.sort()
print("RESULT", json.dumps({"model": name, "right": all_, "of": 72, "english": [e, ne], "other": [o, no], "rules_right": r[0], "rules_english": r[1], "rules_other": r[3],
  "both_right": sum(ok[i] and r[5][i] for i in ok), "only_model": sum(ok[i] and not r[5][i] for i in ok), "only_rules": sum(r[5][i] and not ok[i] for i in ok),
  "seconds_median": round(ts[36], 2), "seconds_slowest": round(ts[-1], 2), "first_seconds": round(first, 1), "load_seconds": round(load, 1), "threads": int(os.environ.get('THREADS', os.cpu_count())),
  "peak_mb": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss // 1024, "file_mb": round(os.path.getsize(path) / 1e6)}))
for l in out: print("ANSWER", l.split('\t')[1], l.split('\t')[3], "right" if ok[l.split('\t')[1]] else "")
