#!/usr/bin/env python3
"""No health words in the words every build has. Google rejected Tenzy over health claims: whatever is about medicines, moods or
sleep lives in src/health and its own translations, so a build made without those tools has none of it. This reads the shared
translations in all nine languages (EveryWordTranslatedTest holds that everything a person can read is in them) and fails on any
health word that isn't in health-words-allowed.txt, where each line says why it may stay. Run from android/."""
import sys
import json, re
W={
"en":r"\b(?:medic\w*|pills?|doses?|dosage|doctors?|diagnos(?!tics\b)\w*|symptoms?|therap\w*|prescri\w*|pharmac\w*|health\w*|blood|heart ?rate|diseases?|illness\w*|patients?|clinic\w*|hospitals?|surgery|nurses?|sick\w*|unwell|calori\w*|vitamins?|allerg\w*|mood|sleep(?:y|ing)?|asleep|snor\w*|insomnia|anxiety|depress\w*|suicid\w*|hearing aid|caregivers?|dentists?|diets?|treatments?|wellness|fitness|refills?)\b",
"es":r"\b(?:medicament\w*|medicinas?|médic\w*|pastillas?|dosis|síntomas?|diagnóstic\w*|terap\w*|farmac\w*|salud(?!o)\w*|sangre|enferm\w*|hospital\w*|cirug\w*|calor[ií]as?|vitaminas?|al[eé]rgi\w*|estado de ánimo|dormir|duerm\w*|sueños?|ronc\w*|insomnio|ansiedad|depresi\w*|suicid\w*|audífonos médicos|cuidador\w*|dentistas?|dietas?|tratamientos?|bienestar)\b",
"fr":r"\b(?:médic\w*|médec\w*|pilules?|cachets?|doses?|symptômes?|diagnosti[cq]\w*|thérap\w*|ordonnances?|pharmac\w*|santé|sang|malad\w*|hôpita\w*|cliniques?|infirm\w*|calories?|vitamines?|allergi\w*|humeurs?|dormir|sommeil|ronfle[rz]\b|insomnie|anxiété|dépressi\w*|suicid\w*|aidants?|dentistes?|régimes?|traitements?|bien-être)\b",
"de":r"\w*(?:medikament|medizin|tablette|dosis|(?<!verteiler)dosen\b|(?<!schw)arzt|(?<!schw)ärzt|symptom|diagnos|therap|rezeptpfl|apotheke|gesundheit|blut\b|krank|klinik|kalorie|vitamin|allerg|stimmungstagebuch|stimmungsverlauf|schlaf(?!zimmer)|schnarch|angststör|depressi|suizid|hörgerät|zahnarzt|\bdiät|behandlung|wohlbefinden)\w*",
"it":r"\b(?:medic\w*|farmac\w*|pillol\w*|compress[ae]\b(?! \w*file)|dos[ei]|sintom\w*|diagnos\w*|terap\w*|salute|sangue|malat\w*|ospedal\w*|clinic\w*|calori\w*|vitamin\w*|allergi\w*|umore|dormire|sonno|russ(?:are|amento)|insonnia|ansia|depressi\w*|suicid\w*|badant\w*|dentist\w*|diet[ae]|trattament\w*|benessere)\b",
"pt":r"\b(?:medicament\w*|remédios?|médic\w*|doses?|sintomas?|diagnóstic\w*|terap\w*|farmác\w*|saúde|sangue|doen\w*|hospita\w*|clínic\w*|calorias?|vitaminas?|al[eé]rgi\w*|humor|dormir|sono|roncar?\b|roncando|insônia|ansiedade|depressão|suic[ií]d\w*|cuidador\w*|dentistas?|dietas?|tratamentos?|bem-estar)\b",
"hi":r"दवा|दवाई|गोली|गोलियाँ|खुराक|डॉक्टर|लक्षण|निदान|इलाज|फ़ार्मेसी|फार्मेसी|सेहत|स्वास्थ्य|खून|बीमार|अस्पताल|कैलोरी|विटामिन|एलर्जी|मूड|नींद|खर्राट|अनिद्रा|अवसाद|आत्महत्या|दंत|डाइट|चिकित्स",
"ja":r"薬|錠剤|服用|投薬|医師|医者|医療|症状|診断|治療|処方|健康|血液|病気|病院|カロリー|ビタミン|アレルギー|睡眠|眠り|眠る|いびき|不眠|不安症|うつ|自殺|介護|歯医者|歯科|ダイエット|食事制限|補聴",
"zh":r"药|服用|剂量|医生|医疗|医院|症状|诊断|治疗|处方|健康|血液|疾病|生病|卡路里|热量|维生素|过敏|心情日记|睡眠|入睡|打鼾|失眠|焦虑|抑郁|自杀|护理|牙医|饮食|节食|助听"}
W={k:re.compile(v,re.I) for k,v in W.items()}
def hits(d):
    o={}
    for k,v in d.items():
        h=[('en',m[0]) for m in W['en'].finditer(k)]+[(l,m[0]) for l,t in v.items() if l in W for m in W[l].finditer(t)]
        if h: o[k]=h
    return o

def main():
    ok = {}
    for l in open("qa/health-words-allowed.txt", encoding="utf-8"):
        if l.strip() and not l.startswith("# "): ok[l.rstrip("\n").replace("\\n", "\n")] = 1
    d = json.load(open("app/src/main/assets/translations.json", encoding="utf-8")); found = hits(d); bad = []
    raw = {l.rstrip("\n").replace("\\n", "\n") for l in open("app/src/test/resources/english-on-purpose.txt", encoding="utf-8")}
    for k, h in found.items():
        if k not in ok: bad.append(f"{k[:140]!r}: " + ", ".join(sorted({f"{l} {w!r}" for l, w in h})))
    for k in ok:
        if k not in found and k not in raw: bad.append(f"{k[:140]!r} is allowed but no longer there: take it out of health-words-allowed.txt")
    meant = [l.rstrip("\n") for l in open("app/src/test/resources/english-on-purpose.txt", encoding="utf-8") if not l.startswith("# ")]
    bad += [f"{l[:140]!r} (english-on-purpose.txt): {W['en'].search(l)[0]!r}" for l in meant if W["en"].search(l) and l.replace("\\n", "\n") not in ok]
    missing = [l for l in ("es", "fr", "de", "it", "pt", "hi", "ja", "zh") if not any(x[0] == l for h in found.values() for x in h)]
    if missing: bad.append(f"nothing was read in {missing}: the check itself is broken")
    if bad: print("HEALTH WORDS in what every build says:"); [print("  ", b) for b in bad]; sys.exit(1)
    print(f"OK: no health words in {len(d)} shared texts in nine languages, but for the {len(ok)} allowed")
if __name__ == "__main__": main()
