"""Words and picture together: the second half of "what is this" for a photo. The same table and steps are in WhatIsIt.swift; change them together."""
import math
# What the phone's picture reader calls things → what that speaks for. Its names come in families; the strongest one of a row counts once.
SAYS = [
    ('animal', 7, 'animal dog cat bird fish reptile insect horse rabbit mammal'), ('plant', 5, 'flower houseplant potted_plant succulent cactus bouquet blossom fern leaf mushroom vegetable_garden'), ('plant', 2.2, 'plant foliage tree shrub'),
    ('food', 5.5, 'food fruit vegetable dessert baked_goods meat cake pizza salad sushi bread cookie rice seafood'), ('food', 2.6, 'plate bowl tableware drink'),
    ('map', 7, 'map'), ('whiteboard', 5.5, 'whiteboard'), ('whiteboard', 4, 'chalkboard'), ('whiteboard', 3, 'flipchart'), ('handwriting', 4, 'handwriting'), ('handwriting', 2, 'sticky_note'),
    ('book-page', 3.4, 'book'), ('book-page', 2, 'newspaper magazine'), ('receipt', 3.2, 'receipt'), ('restaurant-bill', 3.2, 'receipt'), ('address', 4, 'envelope'), ('timetable', 2, 'calendar'), ('ticket', 2.5, 'ticket'),
    ('medicine-label', 4, 'medicine pill syringe'), ('parking-sign', 2, 'street_sign'), ('poster', 2.8, 'sign'), ('poster', 2, 'illustrations painting'), ('id', 5, 'passport'), ('menu', 2, 'menu'), ('slides', 3, 'projector_screen'),
    ('person', 5, 'people adult child baby crowd'), ('place', 5, 'building sky beach mountain cityscape skyline tower street road house bridge garden interior_shop stadium castle'), ('place', 3.2, 'outdoor land interior_room'),
    ('product', 4.4, 'bottle carton shoe handbag watch toy jar cosmetic_tool perfume backpack jewelry consumer_electronics phone camera headphones clothing cup book'), ('object', 4.6, 'machine vehicle automobile car license_plate money coin currency tool furniture computer musical_instrument mailbox bicycle motorcycle boat aircraft toilet_seat bookshelf clock'),
    ('object', 2, 'container material')]
PAPER = 'document printed_page handwriting screenshot receipt map book whiteboard chalkboard sticky_note envelope newspaper calendar'.split()
SEEN = ['person', 'animal', 'plant', 'food', 'product', 'place', 'object']      # told by the picture
WORDS = 'receipt restaurant-bill bill invoice statement expense-sheet form contract letter id business-card menu poster ticket medicine-label food-label price-tag parking-sign list timetable address recipe cv homework slides error email chat scam-like code map book-page writing'.split()


def fuse(p, labels, words, cover, faces=(), animals=(), codes=(), screenshot=False, tall=.03):
    """p: the word model's chances by kind; labels: name → 0...1; cover: how much of the picture is writing. Answers (kind, chance), likeliest first."""
    L = lambda names: max((labels.get(n, 0) for n in names.split()), default=0)
    paper = max(labels.get(n, 0) for n in PAPER); body = min(1.0, words / 14) * (0.35 + 0.65 * min(1, cover / 0.05)); s = {}
    if screenshot: paper = max(paper, .9); body = max(body, min(1, words / 4))
    trust = max(body, paper * min(1, words / 6))
    for k in WORDS: s[k] = trust * math.log(p.get(k, 0) + .004) + (1 - trust) * (-5.2 if k != 'writing' else -2.4)
    for k in SEEN + ['whiteboard', 'handwriting', 'qr']: s[k] = -5.0
    for k, w, names in SAYS:
        v = L(names)
        if v < .08: continue
        if k in SEEN: v *= 1 - .75 * trust * (1 if paper > .3 else .55)
        s[k] = s.get(k, -5.0) + w * v
    # The letters of a poster stand large; a page of a book is many small lines.
    if tall > .07 and not screenshot: s['poster'] += 1.0
    if words > 60 and L('book') > .3: s['menu'] += .8 if p.get('menu', 0) > .02 else 0
    # Writing by hand is a board, a list or a note by what else is there; print beats it.
    h = L('handwriting')
    if L('whiteboard chalkboard') > .25 and h > .3: s['whiteboard'] += 1.6; s['handwriting'] -= 1.5
    if h > .3 and L('printed_page') > h + .1: s['handwriting'] -= 1.2
    if h > .3:
        for k in ('homework', 'list', 'recipe', 'timetable'): s[k] += 1.0 if p.get(k, 0) > .3 else 0
    big = max(faces, default=0); 
    if big > .02: s['person'] += min(3.5, 1.2 + 14 * big) * (1 - .8 * trust * min(1, paper * 1.6))
    if animals: s['animal'] += 4 + 3 * min(1, max(animals) * 3)
    c = max(codes, default=0)
    if codes: s['qr'] += 3.2 + 16 * min(.25, c) - 2.4 * body * (1 if c < .1 else .3)
    m = max(s.values()); e = {k: math.exp(v - m) for k, v in s.items()}; t = sum(e.values())
    return sorted(((k, v / t) for k, v in e.items()), key=lambda a: -a[1])
