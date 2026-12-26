"""Finds the weights that join the word model's chances with what the phone's picture reader calls things (its labels, faces, animals, codes).
A plain softmax over ~100 marks. Fitted on the open pictures that may be used for it; CORD receipts and the pets set are for testing only."""
import json, math, sys
import numpy as np
from scipy.optimize import minimize
from feats import tokens
from gen import KINDS
EXTRA = ['whiteboard', 'handwriting', 'qr', 'person', 'animal', 'plant', 'food', 'product', 'place', 'object']
ALL = KINDS + EXTRA
GROUPS = dict(doc='document', printed='printed_page', hand='handwriting', shot='screenshot', receipt='receipt', book='book', news='newspaper magazine', map='map', board='whiteboard', chalk='chalkboard', flip='flipchart', note='sticky_note', envelope='envelope', calendar='calendar', ticket='ticket',
              sign='sign', street='street_sign', billboard='billboards banner', art='illustrations painting art', people='people adult child baby', clothes='clothing', animal='animal mammal bird fish insect reptile', plant='plant flower', food='food fruit vegetable dessert', table='tableware utensil plate bowl', drink='drink liquid',
              bottle='bottle', box='carton cardboard_box', container='container jar', medicine='medicine', computer='computer computer_monitor laptop television', phone='phone', electronic='consumer_electronics', machine='machine', car='vehicle automobile car', plate='license_plate', money='money coin currency', clock='timepiece clock watch dial',
              tool='tool cord office_supplies', furniture='furniture bookshelf', outdoor='outdoor land grass', sky='sky', building='building domicile structure_house tower', road='road street path', shop='interior_shop', room='interior_room', sport='sport recreation', wood='wood_processed', glass='raw_glass', cloth='material textile', toy='toy', passport='passport', chart='chart diagram')
BASE = ['one', 'body', 'few', 'none', 'cover', 'tall', 'face', 'faces', 'pet', 'qr', 'bar', 'screen', 'wide', 'dose', 'seat', 'money', 'tag', 'contact', 'card']
# Layout cues (26 Dec): the same patterns as Joining.cues in WhatIsIt.swift; keep both in step.
import re as _re
_DOSE = _re.compile(r'\b\d+(?:[.,]\d+)?\s?(?:mg|mcg|ml|iu)\b|\b(?:tablets?|capsules?|comprim[eé]s?|comprimidos?|compresse|tabletten|kapseln|dosage|dose)\b|錠|カプセル|片', _re.I)
_SEAT = _re.compile(r'\b(?:seat|row|gate|platform|sitz|reihe|fila|asiento|rang|posto|coach|car|wagen|voiture)\s*:?\s*\w{1,4}\b|座|席', _re.I)
_DATE = _re.compile(r'\b\d{1,2}[./-]\d{1,2}[./-]\d{2,4}\b'); _TIME = _re.compile(r'\b\d{1,2}[:h]\d{2}\b')
_CONTACT = _re.compile(r'[\w.+-]+@[\w-]+\.\w+|\bwww\.|\b(?:tel|phone|mob|fax|t|m)\s*[.:]\s*\+?\d|\+\d{1,3}[\s\d()-]{7,}', _re.I)
_MONEY = _re.compile(r'[$€£¥₹]\s?\d|\d(?:[.,]\d{2})?\s?(?:[$€£¥₹]|eur|usd|kr|zł|円|元)(?!\w)', _re.I)
def card(texts, words, aspect, tall):
    # A business card: a small card shape, few words, a contact line, and one line much bigger than the rest (the name).
    t = '\n'.join(texts); kinds = sum(bool(x.search(t)) for x in (_re.compile(r'[\w.+-]+@[\w-]+\.\w+'), _re.compile(r'\bwww\.|\.(com|net|org|de|fr|es|it)\b', _re.I), _re.compile(r'\+?\d[\d\s()./-]{7,}\d')))
    shape = 1.0 if 1.4 <= max(aspect, 1 / max(aspect, 1e-6)) <= 1.9 else 0.0
    return min(1.0, (kinds / 2) * (1.0 if 4 <= words <= 45 else 0.0) * (0.6 + 0.2 * shape + 0.2 * (1.0 if tall >= .04 else 0.0)))
def cues(texts, words, aspect=0.75, tall=0.0):
    t = '\n'.join(texts); money = 1.0 if _MONEY.search(t) else 0.0
    return dict(dose=1.0 if _DOSE.search(t) else 0.0, seat=1.0 if _SEAT.search(t) or (_DATE.search(t) and _TIME.search(t)) else 0.0, money=money, tag=money if words <= 15 else 0.0, contact=1.0 if _CONTACT.search(t) and words <= 40 else 0.0, card=card(texts, words, aspect, tall))
MARKS = BASE + ['g:' + g for g in GROUPS]
def row(j, p, l, meta):
    """The marks of one picture. p: the word model's chances in KINDS order (None with no words)."""
    lab = {a: b for a, b in j['labels']}; w = sum(len([t for t in tokens(x[0]) if t[0] not in '#$€£¥₹%']) for x in l); cov = sum(x[3] * x[4] for x in l); tall = max((x[4] for x in l), default=0)
    f = dict(one=1, body=min(1, math.log1p(w) / 5), few=1.0 if w < 6 else 0.0, none=1.0 if w == 0 else 0.0, cover=min(1, cov / .3), tall=min(1, tall / .2), face=min(1, 5 * max(j['faces'], default=0) ** .5), faces=1.0 if j['faces'] else 0.0,
             pet=1.0 if j['animals'] else 0.0, qr=min(1, 3 * max([c['area'] for c in j['codes'] if 'QR' in c['kind'] or 'Aztec' in c['kind']], default=0) ** .5) + (.3 if meta['qr'] else 0), bar=min(1, 3 * max([c['area'] for c in j['codes']], default=0) ** .5) if meta['bar'] else 0, screen=float(meta['screenshot']), wide=1.0 if j['w'] > j['h'] else 0.0, **cues([x[0] for x in l], w, j['w'] / max(1, j['h']), tall))
    v = [f[k] for k in BASE] + [max((lab.get(n, 0) for n in g.split()), default=0) for g in GROUPS.values()]
    r = min(1, w / 10); lp = [r * math.log((p[k] if p is not None else 0) + .003) + (1 - r) * math.log(.03) for k in range(len(KINDS))]
    return v, lp
# What each label speaks for before anything is fitted; the fit moves away from it only as far as the pictures ask.
SAYS = {'receipt': 'receipt restaurant-bill', 'book': 'book-page', 'map': 'map', 'board': 'whiteboard', 'chalk': 'whiteboard', 'hand': 'handwriting', 'envelope': 'address letter', 'ticket': 'ticket', 'sign': 'poster', 'street': 'parking-sign place', 'billboard': 'poster', 'people': 'person', 'animal': 'animal', 'plant': 'plant', 'food': 'food',
        'bottle': 'product', 'box': 'product', 'medicine': 'medicine-label', 'electronic': 'object', 'machine': 'object', 'car': 'object', 'money': 'object', 'clock': 'object', 'outdoor': 'place', 'building': 'place', 'shop': 'place', 'passport': 'id', 'toy': 'product object', 'calendar': 'timetable', 'news': 'book-page', 'plate': 'object'}
def start():
    W = np.zeros((len(ALL), len(MARKS))); W[:, 0] = -1
    for g, ks in SAYS.items():
        for k in ks.split(): W[ALL.index(k), MARKS.index('g:' + g)] = 3
    W[ALL.index('animal'), MARKS.index('pet')] = 5; W[ALL.index('qr'), MARKS.index('qr')] = 5; W[ALL.index('qr'), MARKS.index('bar')] = 3; W[ALL.index('person'), MARKS.index('face')] = 4; W[ALL.index('writing'), 0] = -1.6; W[ALL.index('business-card'), MARKS.index('card')] = 4
    for k in EXTRA: W[ALL.index(k), MARKS.index('body')] = -2; W[ALL.index(k), 0] = -3
    return W
def forward(W, a, V, LP):
    Z = V @ W.T; Z[:, :len(KINDS)] += a * LP; Z[:, len(KINDS):] += a * math.log(.03); Z -= Z.max(1, keepdims=True); E = np.exp(Z); return E / E.sum(1, keepdims=True)
def fit(V, LP, ok, lam, weight):
    W0 = start(); n = len(V); K = len(ALL)
    def loss(x):
        W = x[:-1].reshape(W0.shape); a = x[-1]; P = forward(W, a, V, LP); good = (P * ok).sum(1); G = P - P * ok / np.maximum(good, 1e-9)[:, None]; G *= weight[:, None]
        g = G.T @ V; full = np.concatenate([LP, np.full((n, K - len(KINDS)), math.log(.03))], 1); ga = (G * full).sum()
        return -(weight * np.log(np.maximum(good, 1e-9))).sum() + lam * ((W - W0) ** 2).sum() + 4 * (a - .7) ** 2, np.append((g + 2 * lam * (W - W0)).ravel(), ga + 8 * (a - .7))
    r = minimize(loss, np.append(W0.ravel(), .7), jac=True, method='L-BFGS-B', options=dict(maxiter=300)); return r.x[:-1].reshape(W0.shape), r.x[-1]
