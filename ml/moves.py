"""What the texts of the catalog say about places, directions and contacts, for body_fit.py.

TOUCH: frames, hand, part of the hand, what it touches. AIM: frames, hand, what points, where. Frames are (first, last)
or a list of moments. Directions are the ones of the signer: front is toward the viewer, in is toward the other side of the
body and out is away from it. Hand 0 is the right one, the one that leads. PATH is the way of the wrist when the text describes a clean movement
(a circle, a wave), and TWIST the turn of the forearm in degrees.
"""
import math

import numpy as np
import torch

KNUCKLE = .31
# Parts of the hand: points and their weights, and how far out of the palm (- is the back) in palm lengths.
PART = {'thumb': ({4: 1}, .0), 'index': ({8: 1}, 0), 'middle': ({12: 1}, 0), 'tips': ({8: .34, 12: .33, 16: .33}, 0), 'two tips': ({8: .5, 12: .5}, 0),
        'palm': ({0: .4, 5: .2, 9: .2, 17: .2}, .18), 'back': ({0: .3, 5: .25, 9: .25, 17: .2}, -.13), 'knuckles': ({5: .5, 9: .5}, -.16),
        'finger backs': ({7: .5, 11: .5}, -.08), 'finger middle': ({6: .5, 7: .5}, 0), 'fist': ({6: .5, 10: .5}, 0), 'bud': ({4: .3, 8: .35, 12: .35}, 0),
        'wrist': ({0: 1}, 0), 'pinch': ({4: .5, 7: .5}, -.0), 'thumb side': ({5: .5, 2: .5}, 0), 'little side': ({17: .6, 0: .4}, 0), 'heel': ({0: .8, 17: .1, 5: .1}, .15),
        'heart of hand': ({9: 1}, 0)}
# Places of the head and of the body, for the right hand. The left hand has the mirror of them.
HEAD = {'chin': (0, -.185, .34), 'under chin': (-.02, -.23, .27), 'mouth': (0, -.055, .39), 'lips': (-.02, -.06, .39), 'cheek': (-.155, -.01, .30), 'jaw': (-.17, -.12, .24),
        'temple': (-.215, .17, .20), 'ear': (-.29, .06, -.02), 'mouth side': (-.07, -.06, .37)}
BODY = {'chest': (-.18, -.24, .26), 'heart': (.18, -.42, .28), 'waist': (.16, -1.0, .24)}
WAY = {'front': (0, 0, 1), 'back': (0, 0, -1), 'up': (0, 1, 0), 'down': (0, -1, 0), 'in': (1, 0, 0), 'out': (-1, 0, 0)}

TOUCH, AIM, PLACE, TWIST, PATH, SHIFT, FREE, SQUEEZE = {}, {}, {}, {}, {}, {}, {}, {}
# Hands that keep one shape: the clip, the hand and the frame where that shape is best.
L_HAND = ('W_lunes', 0, 23)
HOLD = {'L_K': {0: ('L_K', 0, 0)}, 'L_X': {0: ('L_X', 0, 0)}, 'L_L': {0: L_HAND}, 'L_G': {0: L_HAND}, 'N_5': {0: ('N_5', 0, 29)}, 'N_7': {0: L_HAND},
        'W_lunes': {0: L_HAND}, 'W_lento': {0: L_HAND, 1: L_HAND}, 'W_marzo': {0: ('W_marzo', 0, 4)}, 'W_noviembre': {0: ('W_noviembre', 0, 0)},
        'W_julio': {0: ('W_julio', 0, 0)}, 'W_rapido': {0: ('L_R', 0, 0)}, 'W_emergencia': {0: ('W_enero', 0, 0), 1: ('W_enero', 0, 0)}}
ALL = (0, 99)


def wave(i, period, start=0.):
    return math.sin(2 * math.pi * (i / period + start))


def word(name, touch=(), aim=(), place=(), twist=None, path=None, shift=None, free=(), squeeze=None):
    for table, x in ((TOUCH, touch), (AIM, aim), (PLACE, place), (TWIST, twist), (PATH, path), (SHIFT, shift), (FREE, free), (SQUEEZE, squeeze)):
        if x:
            for n in name.split():
                table[n if n[1] == '_' else 'W_' + n] = x


# Letters. The hand is beside the face, in front of the shoulder.
UPRIGHT = (-.66, .10, .44)
LETTER = {}
for one in 'ABDELRSTUVW':
    word('L_' + one, aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')])
word('L_C L_O', aim=[(ALL, 0, 'palm', 'in ~front'), (ALL, 0, 'hand', 'up')])
word('L_F L_I L_P', aim=[(ALL, 0, 'palm', 'front ~in'), (ALL, 0, 'hand', 'up')])


def hook(i):
    """The way of the hand in the J: straight down and then a curve."""
    down, turn = min(1, max(0, (i - 9) / 10)), min(1, max(0, (i - 19) / 9))
    return (-.62 + .15 * (1 - math.cos(math.pi * turn)), .16 - .40 * down - .10 * math.sin(math.pi * turn) + .08 * turn, .52)


word('L_J', aim=[(ALL, 0, 'pinky', 'up'), ((0, 14), 0, 'palm', 'front ~in'), ((28, 99), 0, 'palm', 'in')], path={0: hook}, free=[(0, 'turn', .05)])
word('L_G L_H', aim=[(ALL, 0, 'palm', 'back'), (ALL, 0, 'hand', 'in'), (ALL, 0, 'thumb', 'up')])
word('L_M L_N L_NN', aim=[(ALL, 0, 'fingers', 'down', 2), (ALL, 0, 'palm', 'back ~down'), (ALL, 0, 'fore', 'front in ~up', .6)], free=[(0, 'turn', .02)])
word('L_M L_N', twist=lambda i: 64)
word('L_NN', twist=lambda i: 66 + 20 * wave(i, 15))
word('L_Q', aim=[(ALL, 0, 'palm', 'down')])
word('L_K', aim=[((0, 6), 0, 'hand', 'front ~up'), ((0, 6), 0, 'palm', 'down ~front'), ((14, 23), 0, 'hand', 'up'), ((14, 23), 0, 'palm', 'front ~in'), ([29], 0, 'hand', 'front ~up')], path={0: lambda i: (-.62, -.10, .46)}, free=[(0, 'turn', .02)])
word('L_X', aim=[(ALL, 0, 'palm', 'in'), (ALL, 0, 'hand', 'up ~front')], path={0: lambda i: (-.62, -.10, .52 - .12 * math.cos(2 * math.pi * i / 12.75))}, free=[(0, 'depth', 3), (0, 'turn', .3)])
word('L_Y', aim=[(ALL, 0, 'palm', 'back'), (ALL, 0, 'hand', 'up')])
word('L_Z', aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'index', 'up')])
LETTER.update({'L_M': (-.44, -.46, .62), 'L_N': (-.44, -.46, .62), 'L_NN': (-.44, -.46, .62), 'L_G': (-.36, -.14, .56), 'L_H': (-.36, -.14, .56),
               'L_Q': (-.48, -.22, .62), 'L_Y': (-.60, .05, .48), 'L_J': (-.60, .08, .52), 'L_Z': (-.55, .08, .55)})

# Numbers
word('N_1 N_2 N_3 N_4 N_5', aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')])
word('N_5', path={0: lambda i: (-.66, -.10, .44)}, aim=AIM['N_5'])
word('N_6', aim=[(ALL, 0, 'palm', 'back ~in'), (ALL, 0, 'thumb', 'up')])
word('N_7 N_8', aim=[(ALL, 0, 'palm', 'back')])
word('N_9', aim=[(ALL, 0, 'palm', 'back'), (ALL, 0, 'hand', 'up ~in')])
word('N_10', aim=[(ALL, 0, 'hand', 'front ~in'), ((0, 7), 0, 'palm', 'up'), ((19, 99), 0, 'palm', 'down')], path={0: lambda i: (-.46, -.30, .62)}, free=[(0, 'turn', .02)], twist=lambda i: -80 + 165 * min(1, max(0, (i - 8) / 10)))

# People
word('yo', touch=[((9, 29), 0, 'index', 'chest', 2)], aim=[(ALL, 0, 'palm', 'back ~down', .5), (ALL, 0, 'index', 'in ~back'), (ALL, 0, 'fore', 'up in front', .4)],
     place=[([0, 1], 0, 'index', (-.26, -.06, .78))], free=[(0, 'place', .02), (0, 'depth', .05), (0, 'turn', .05)])
word('nosotros', aim=[(ALL, 0, 'index', 'up ~in')])
word('mama', touch=[([4, 14, 24], 0, 'finger backs', 'chin')], aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')],
     place=[([9, 19, 29], 0, 'finger backs', (None, None, .72))], free=[(0, 'place', .3), (0, 'depth', .2)])
word('papa', touch=[([13, 23], 0, 'knuckles', 'chin')], aim=[(ALL, 0, 'palm', 'front ~in'), (ALL, 0, 'index', 'up')],
     place=[([5, 18, 29], 0, 'knuckles', (None, None, .72))], free=[(0, 'place', .3), (0, 'depth', .2)])
word('hijo', aim=[((0, 16), 0, 'palm', 'back', 2), ((21, 29), 0, 'hand', 'in front'), ((21, 29), 0, 'palm', 'up back')],
     place=[((22, 29), 0, 'bud', (-.02, -.74, .62))], free=[(0, 'place', .35)])
word('hija', touch=[([18], 0, 'index', 'cheek'), ((25, 29), 0, 'index', 'jaw')],
     aim=[((0, 5), 0, 'palm', 'back'), ((9, 12), 0, 'palm', 'up back'), ((9, 12), 0, 'hand', 'in front'), ((17, 29), 0, 'index', 'up in ~back')],
     place=[((9, 11), 0, 'bud', (-.02, -.74, .62))], free=[(0, 'place', .3), (0, 'turn', .3)])

word('esposo', touch=[((4, 26), 0, 'palm', 'palm .10')],
     aim=[(ALL, 0, 'palm', 'down'), (ALL, 1, 'palm', 'up'), ((4, 26), 0, 'hand', 'in front'), ((4, 26), 1, 'hand', 'in front')],
     place=[((4, 26), 0, 'palm', (0, -.36, .74)), ([0], 0, 'palm', (-.22, -.24, .74)), ([0], 1, 'palm', (.22, -.46, .74))], squeeze=.012,
     free=[(0, 'place', .05), (1, 'place', .05), (0, 'depth', .1), (1, 'depth', .1), (0, 'turn', .05), (1, 'turn', .05)])
word('esposa', touch=[((0, 8), 0, 'palm', 'palm .10'), ([16], 0, 'index', 'cheek'), ((24, 29), 0, 'index', 'jaw')],
     aim=[((0, 9), 0, 'palm', 'down'), ((0, 11), 1, 'palm', 'up'), ((0, 9), 0, 'hand', 'in front'), ((0, 9), 1, 'hand', 'in front'),
          ((15, 29), 0, 'index', 'up in ~back')],
     place=[((0, 8), 0, 'palm', (0, -.36, .74)), ((18, 29), 1, 'palm', (.62, -1.55, .10))], squeeze=.012,
     free=[(0, 'place', .2), (1, 'place', .1), (0, 'depth', .2), (1, 'depth', .1), (0, 'turn', .1), (1, 'turn', .1)])

# Talk
word('si', aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')], path={0: lambda i: (-.62, -.02, .46)})
word('no', aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')])
word('bien', touch=[((6, 18), 0, 'tips', 'chin')], aim=[(ALL, 0, 'palm', 'back ~up'), ((6, 18), 0, 'hand', 'up in back')],
     place=[((27, 29), 0, 'palm', (-.24, -.34, .92)), ([0], 0, 'tips', (-.20, .30, .72))], free=[(0, 'place', .1), (0, 'depth', .1), (0, 'turn', .3)])
word('mal', aim=[((0, 14), 0, 'palm', 'down'), ((0, 14), 0, 'hand', 'in'), ((24, 29), 0, 'palm', 'front'), ((24, 29), 0, 'hand', 'up')], place=[((25, 29), 0, 'wrist', (-.50, .22, .48))])
word('pregunta', aim=[(ALL, 0, 'palm', 'front ~in'), (ALL, 0, 'hand', 'up ~front')], path={0: lambda i: (-.60, -.12 + .11 * wave(i, 14.5, .25), .56 + .13 * wave(i, 14.5))})
word('duda', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'front ~in'), ('hand', 'up'))])
word('como', touch=[((18, 29), 0, 'finger middle', 'finger middle .15')], aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'down ~back'), ('hand', 'front ~in'), ('fingers', 'down ~in'))],
     place=[((18, 29), 0, 'finger middle', (-.07, None, None)), ((18, 29), 1, 'finger middle', (.07, None, None))], free=[(0, 'place', .4), (1, 'place', .4)])
word('cuantos', aim=[(ALL, 0, 'palm', 'back'), ((9, 26), 0, 'hand', 'up')], place=[((0, 4), 0, 'fist', (-.42, -.74, .55)), ([29], 0, 'fist', (-.52, -.02, .55))], free=[(0, 'place', .5)])
word('por_que', touch=[([10], 0, 'palm', 'back .03')], aim=[(ALL, 1, 'palm', 'down'), (ALL, 1, 'hand', 'in ~front'), ([10], 0, 'palm', 'down'), ((17, 29), 0, 'index', 'up'), ((17, 29), 0, 'palm', 'back')],
     path={1: lambda i: (.28, -.52, .60)}, free=[(0, 'place', .5)])
word('para_que', touch=[((1, 5), 0, 'index', 'temple')], aim=[((0, 6), 0, 'index', 'in ~up ~back'), ((13, 15), 0, 'index', 'down', 2), ((20, 29), 0, 'index', 'up'), ((20, 29), 0, 'palm', 'back')],
     place=[((13, 15), 0, 'wrist', (-.34, -.08, .66))], free=[(0, 'place', .3), (0, 'turn', .1)])

# Time
word('hoy', aim=[(ALL, 0, 'thumb', 'down', 1.6), (ALL, 0, 'palm', 'front ~out')], free=[(0, 'turn', .3)])
ARC = lambda i: .5 - .5 * math.cos(math.pi * min(1, max(0, (i - 2) / 11, 0)))
word('ahora', aim=[(ALL, k, 'palm', 'back') for k in (0, 1)] + [([0, 1, 28, 29], k, 'hand', 'up in') for k in (0, 1)] + [((9, 20), k, 'hand', 'up ~out') for k in (0, 1)],
     path={k: lambda i, x=x, z=z: (x * (-.02 + .66 * (ARC(i) - ARC(i - 15))), -.38 + .20 * math.sin(math.pi * (ARC(i) - ARC(i - 15))) - .06 * (ARC(i) - ARC(i - 15)), z + (.62 - z) * (ARC(i) - ARC(i - 15))) for k, x, z in ((0, -1, .84), (1, 1, .58))},
     free=[(0, 'turn', .1), (1, 'turn', .1)])
word('ayer', touch=[([3, 15, 27], 0, 'thumb', 'cheek'), ([9, 21], 0, 'thumb', 'ear')], aim=[(ALL, 0, 'palm', 'front ~in', .5), (ALL, 0, 'thumb', 'in ~back')], free=[(0, 'place', .03), (0, 'depth', .05), (0, 'turn', .1)])
word('manana', touch=[(ALL, 0, 'thumb', 'cheek')], aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up')], free=[(0, 'place', .1), (0, 'turn', .3)])
word('siempre', touch=[([15], 0, 'thumb', 'jaw')], aim=[(ALL, 0, 'thumb', 'up'), (ALL, 0, 'palm', 'back ~in')], place=[([0], 0, 'fist', (.24, -.12, .58)), ([29], 0, 'fist', (-.30, -.22, .86))], free=[(0, 'place', .4), (0, 'turn', .2)])
word('nunca', aim=[([0, 1], 0, 'index', 'up ~in'), ((4, 15), 0, 'index', 'up'), ([22, 23], 0, 'index', 'up in'), ([28, 29], 0, 'index', 'down', 2)], place=[([0], 0, 'two tips', (-.06, .52, .62))])
DAY = [(ALL, 0, 'palm', 'front'), (ALL, 0, 'hand', 'up', 1.6)]
word('lunes martes miercoles jueves viernes sabado domingo', aim=DAY, path={0: lambda i: (-.62 + .15 * wave(i, 14.5), -.02 - .15 * wave(i, 14.5, .25), .54)})
MONTH = lambda i: 34 + 52 * wave(i, 14.5, .25)
word('enero febrero mayo junio julio agosto septiembre octubre noviembre diciembre', aim=[(ALL, 0, 'hand', 'up', 2.5)], twist=MONTH, path={0: lambda i: (-.62, -.04, .46)})
word('marzo', aim=[(ALL, 0, 'hand', 'in ~up'), (ALL, 0, 'palm', 'back ~down', .5)], path={0: lambda i: (-.84 + .10 * wave(i, 14.5), .48 - .10 * wave(i, 14.5, .25), .34)})
word('abril', aim=[(ALL, 0, 'palm', 'front ~in'), (ALL, 0, 'hand', 'up')], path={0: lambda i: (-.66 + .10 * wave(i, 14.5), .30 - .10 * wave(i, 14.5, .25), .36)})

# Actions
word('comer', touch=[([5, 17], 0, 'bud', 'mouth')], aim=[(ALL, 0, 'palm', 'back ~down'), (ALL, 0, 'hand', 'in ~up back')],
     place=[([0, 11, 24], 0, 'bud', (-.20, .30, .84)), ([29], 0, 'bud', (-.24, .20, .84))], free=[(0, 'place', .05), (0, 'depth', .05), (0, 'turn', .1)])
word('beber', touch=[([9, 27], 0, 'thumb', 'mouth')], aim=[([9, 27], 0, 'thumb', 'in back ~down'), ([9, 27], 0, 'palm', 'front ~down', .6), ([0, 18], 0, 'thumb', 'up in'), ([0, 18], 0, 'palm', 'front ~in', .6)],
     place=[([0, 18], 0, 'thumb', (-.30, .34, .74))], free=[(0, 'place', .1), (0, 'depth', .1), (0, 'turn', .1)])
word('cocinar', aim=[(ALL, 0, 'hand', 'in'), (ALL, 0, 'thumb', 'up'), (ALL, 0, 'palm', 'back'), (ALL, 1, 'hand', 'in front'), (ALL, 1, 'thumb', 'up'), (ALL, 1, 'palm', 'in back')], path={1: lambda i: (.44, -.38, .62)},
     free=[(1, 'turn', .1)], shift={0: (-.06, -.02, 0, 1)})
word('dormir', touch=[((0, 4), 0, 'index', 'temple'), ((8, 29), 0, 'index', 'cheek')], aim=[(ALL, 0, 'index', 'up in ~back')], free=[(0, 'place', .1), (0, 'depth', .2), (0, 'turn', .15)])
word('descansar', touch=[((21, 29), 0, 'back', 'palm .20')], aim=[(ALL, 1, 'palm', 'up'), (ALL, 1, 'hand', 'in ~front'), ((21, 29), 0, 'palm', 'up'), ((21, 29), 0, 'hand', 'in ~front'), ((3, 13), 0, 'palm', 'back')],
     path={1: lambda i: (.30, -.74, .58)}, free=[(0, 'place', .4), (0, 'depth', .4), (0, 'turn', .4)])
word('caminar', aim=[(ALL, 0, 'fingers', 'down', 2), (ALL, 0, 'palm', 'back ~down'), (ALL, 0, 'fore', 'front in ~up', .6)], path={0: lambda i: (-.62 + .50 * i / 29, -.46 + .02 * wave(i, 5), .66)}, free=[(0, 'turn', .02)])
word('correr', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'in'), ('hand', 'front ~up'))],
     path={0: lambda i: (-.60, -.40 + .10 * wave(i, 10), .50 + .20 * wave(i, 10)), 1: lambda i: (.60, -.40 - .10 * wave(i, 10), .50 - .20 * wave(i, 10))})
IR = lambda i: .5 - .5 * math.cos(math.pi * min(1, max(0, (i - 2) / 10)))
word('ir', aim=[(ALL, k, 'palm', 'in ~back') for k in (0, 1)] + [(ALL, k, 'hand', 'up front') for k in (0, 1)],
     path={0: lambda i: (-.24, .16 - .72 * (IR(i) - IR(i - 14)), .62 + .10 * (IR(i) - IR(i - 14))), 1: lambda i: (.24, -.56 + .72 * (IR(i) - IR(i - 14)), .72 - .10 * (IR(i) - IR(i - 14)))})
word('estudiar', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'back'), ('hand', 'up ~in'))], path={k: lambda i, x=x, t=t: (x * (.36 + .07 * wave(i, 14.5, t + .25)), .11 + .09 * wave(i, 14.5, t), .72 + .05 * wave(i, 14.5, t + .25)) for k, x, t in ((0, -1, 0), (1, 1, .5))})
word('trabajar', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'down'), ('hand', 'front ~in'))], free=[(0, 'turn', .1), (1, 'turn', .1)],
     path={0: lambda i: (-.31 + .07 * wave(i, 7.25), -.36, .62 + .16 * wave(i, 14.5)), 1: lambda i: (.31 - .07 * wave(i, 7.25), -.36, .62 - .16 * wave(i, 14.5))})
word('recibir', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'back'), ('index', 'up ~in'))], path={
    0: lambda i: (-.32, -.34 + .12 * wave(i, 14.5, .25), .66 + .22 * wave(i, 14.5, .25)), 1: lambda i: (.32, -.34 + .12 * wave(i, 14.5, .25), .66 + .22 * wave(i, 14.5, .25))})
word('interpretar', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('pinky', 'up'), ('palm', 'in ~back'))], path={
    0: lambda i: (-.32 - .10 * wave(i, 10), .02, .66), 1: lambda i: (.32 + .10 * wave(i, 10), .02, .66)})

# Animals
word('perro', shift={0: (0, .24, 0, 1)})
word('gato', aim=[(ALL, 0, 'palm', 'back')])
word('pollo', touch=[(ALL, 0, 'knuckles', 'lips')], aim=[(ALL, 0, 'palm', 'front'), (ALL, 0, 'index', 'front ~up ~in', .5), (ALL, 0, 'fore', 'up ~in', .5)], free=[(0, 'place', .1), (0, 'depth', .1), (0, 'turn', .3)])
word('abeja', touch=[((18, 23), 0, 'two tips', 'lips')], aim=[((0, 13), k, w, d) for k in (0, 1) for w, d in (('palm', 'front ~down'), ('hand', 'up ~out'))] + [((18, 23), 0, 'hand', 'up in back'), ((18, 29), 0, 'palm', 'back')],
     place=[((20, 29), 1, 'palm', (.62, -1.55, .10))], path={0: lambda i: (-.74, -.02 + .07 * wave(i, 4), .42) if i < 14 else None, 1: lambda i: (.74, -.02 + .07 * wave(i, 4), .42) if i < 14 else None},
     free=[(0, 'turn', .2), (1, 'turn', .1), (1, 'place', .2)])
word('camaron', aim=[(ALL, 0, 'hand', 'up ~in', 2), (ALL, 0, 'palm', 'back')], path={0: lambda i: (.14, -.30, .58)}, free=[(0, 'turn', .1)])

# How things are
word('frio', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'in'), ('hand', 'front ~up'))],
     path={0: lambda i: (-.50 + .05 * wave(i, 5), -.30, .58), 1: lambda i: (.50 - .05 * wave(i, 5), -.30, .58)})
word('caliente', aim=[(ALL, 0, 'palm', 'back ~in'), (ALL, 0, 'hand', 'up in')], path={0: lambda i: (-.32, .20 - .13 * (1 - wave(i, 14.5, .25)), .66)}, free=[(0, 'turn', .1)])
word('cansado', aim=[(ALL, k, 'palm', 'back') for k in (0, 1)])
word('confundido', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'back'), ('hand', 'up ~in'))], path={k: lambda i, x=x, t=t, z=z: (x * (.36 + .18 * wave(i, 14.5, t + .25)), .21 + .12 * wave(i, 14.5, t), z) for k, x, t, z in ((0, -1, 0, 1.02), (1, 1, .5, .75))})
word('enfermo', touch=[((1, 5), 0, 'index', 'temple'), ([14, 25], 0, 'index', 'back .02')], aim=[(ALL, 1, 'palm', 'down'), (ALL, 1, 'hand', 'in ~front'), (ALL, 0, 'thumb', 'up', .4), ([14, 25], 0, 'index', 'in down')],
     path={1: lambda i: (.34, -.50, .60)}, free=[(0, 'place', .4), (0, 'turn', .4), (0, 'depth', .2)])
word('dolor', aim=[(ALL, 0, 'hand', 'up in')])
word('rapido', aim=[(ALL, 0, 'palm', 'down'), (ALL, 0, 'hand', 'in')], path={0: lambda i: (-.48 + .15 * wave(i, 10), .20, .52)}, free=[(0, 'turn', .1)])
word('lento', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'in ~back'), ('index', 'up ~front ~in'))],
     path={0: lambda i: (-.30, -.24 + .15 * wave(i, 29, .25), .58 + .13 * wave(i, 29)), 1: lambda i: (.30, -.24 - .15 * wave(i, 29, .25), .58 - .13 * wave(i, 29))},
     free=[(0, 'turn', .05), (1, 'turn', .05)])

# Health
FIST = dict(path={1: lambda i: (.34, -.46, .58)})
UNDER = [(ALL, 1, 'palm', 'down'), (ALL, 1, 'hand', 'in ~front')]
word('doctor', touch=[([13, 22], 0, 'middle', 'back .01')], aim=UNDER + [(ALL, 0, 'palm', 'down ~back'), ((10, 29), 0, 'hand', 'in ~front')], place=[([17, 18, 27, 28, 29], 0, 'middle', (.12, -.18, .66)), ([0], 0, 'middle', (-.24, .52, .60))],
     free=[(0, 'place', .2), (0, 'depth', .1), (0, 'turn', .3), (1, 'turn', .2)], **FIST)
word('hospital', touch=[((1, 4), 0, 'two tips', 'temple'), ([14, 28, 29], 0, 'finger middle', 'back .03')], aim=UNDER + [((0, 5), 0, 'hand', 'in ~up'), ((12, 29), 0, 'hand', 'in ~front'), ((12, 29), 0, 'palm', 'down')],
     place=[([21], 0, 'two tips', (-.12, .06, .62))], free=[(0, 'place', .1), (0, 'depth', .1), (0, 'turn', .2), (1, 'turn', .2)], **FIST)
word('farmacia', touch=[([10, 19, 28], 0, 'pinch', 'back .02')], aim=UNDER + [(ALL, 0, 'palm', 'down ~front'), (ALL, 0, 'hand', 'in')], place=[([0], 0, 'pinch', (-.24, .46, .64)), ([14, 23], 0, 'pinch', (.10, -.20, .64))],
     free=[(0, 'place', .05), (0, 'depth', .05), (0, 'turn', .2), (1, 'turn', .2)], **FIST)
word('ambulancia', aim=[(ALL, 0, 'hand', 'in'), (ALL, 0, 'thumb', 'up'), (ALL, 0, 'palm', 'back'), (ALL, 1, 'index', 'up', 2), (ALL, 1, 'palm', 'back ~in')],
     path={0: lambda i: (-.16 + .16 * wave(i, 15), .24, .64), 1: lambda i: (.22 + .16 * wave(i, 15), -.56, .66)}, free=[(0, 'depth', 5), (1, 'depth', 5), (0, 'place', 2), (1, 'place', 2), (1, 'turn', .1), (0, 'turn', .3)])


def alarm(side):
    """Beside the head, out and down in an arc, across the chest and back up."""
    stops = [(0, (.60, .30, .52)), (4, (.60, .30, .52)), (9, (.86, .06, .60)), (14, (.62, -.34, .66)), (18, (-.16, -.30, .84 if side == 0 else .56)), (24, (.52, .02, .60)), (29, (.60, .30, .52))]

    def at(i):
        for (a, p), (b, q) in zip(stops, stops[1:]):
            if i <= b:
                t = (i - a) / (b - a)
                x, y, z = (u + (v - u) * t for u, v in zip(p, q))
                return (-x if side == 0 else x), y, z
        return at(29)
    return lambda i: tuple(sum(at(min(29, max(0, i + d)))[k] * w for d, w in ((-1, .25), (0, .5), (1, .25))) for k in range(3))


word('emergencia', aim=[(ALL, k, w, d) for k in (0, 1) for w, d in (('palm', 'front'), ('hand', 'up'))], path={0: alarm(0), 1: alarm(1)}, free=[(0, 'turn', .1), (1, 'turn', .1)])

# The frame of the picture, when the one in the middle is not the best
COVER = {'W_yo': 14, 'W_nosotros': 7, 'W_hija': 18, 'W_esposa': 20, 'W_si': 0, 'W_no': 0, 'W_pregunta': 0, 'W_duda': 11, 'W_cuantos': 14, 'W_por_que': 22,
         'W_para_que': 4, 'W_ahora': 0, 'W_manana': 4, 'W_siempre': 7, 'W_nunca': 22, 'W_lunes': 7, 'W_martes': 7, 'W_miercoles': 7, 'W_jueves': 7,
         'W_viernes': 7, 'W_domingo': 7, 'W_comer': 4, 'W_beber': 11, 'W_cocinar': 11, 'W_dormir': 22, 'W_descansar': 25, 'W_caminar': 17,
         'W_correr': 7, 'W_ir': 11, 'W_estudiar': 11, 'W_pollo': 4, 'W_abeja': 4, 'W_camaron': 25, 'W_cansado': 11, 'W_lento': 22, 'W_enero': 0,
         'W_febrero': 14, 'W_marzo': 4, 'W_mayo': 0, 'W_junio': 0, 'W_julio': 0, 'W_agosto': 0, 'W_septiembre': 0, 'W_octubre': 0, 'W_emergencia':
         29, 'L_J': 4, 'N_9': 0, 'N_10': 0, 'L_K': 15, 'W_perro': 5}


def place(name):
    """Middle of the hand for letters."""
    return LETTER.get(name, UPRIGHT)


# Recordings that repeat the movement: the moment of the recording for every frame. The 9 closes once and stays closed.
TIME = {'N_9': lambda i: 10 + 6 * min(1, max(0, (i - 7) / 10))}


def palm_of(p):
    """Ahead, across and out of the palm, as columns, for one hand or many."""
    ahead = p[..., 9, :] - p[..., 0, :]
    size = np.linalg.norm(ahead, axis=-1)
    ahead = ahead / size[..., None]
    out = np.cross(ahead, p[..., 17, :] - p[..., 5, :])
    out = out / np.linalg.norm(out, axis=-1, keepdims=True)
    return np.stack([ahead, np.cross(out, ahead), out], -1), size


def keep(hand, model, mirror):
    """The hand has the shape of the model in all the frames, and turns and moves as it did."""
    model = model * [-1, 1, 1] if mirror else model
    frame, size = palm_of(model)
    local = (model - model[0]) @ frame / size
    frames, sizes = palm_of(hand)
    hand[:] = hand[:, :1] + np.einsum('kj,nij->nki', local, frames) * sizes[:, None, None]


def prepare(clips):
    """Changes that the recordings need before anything else."""
    best = {(c, side, f): v[f, side * 63:side * 63 + 63].reshape(21, 3).copy() for h in HOLD.values() for c, side, f in h.values()
            for name, _, _, _, v in clips if name == c}
    for name, flags, fps, seen, v in clips:
        if name in TIME:
            at = np.array([TIME[name](i) for i in range(len(v))])
            low = np.minimum(at.astype(int), len(v) - 2)
            v[:] = v[low] * (1 - (at - low))[:, None] + v[low + 1] * (at - low)[:, None]
        if name == 'W_comer':
            # The other hand only rests.
            seen[:] = [(a, 0) for a, _ in seen]
            v[:, 63:126] = 0
        for side in (0, 1):
            hand = v[:, side * 63:side * 63 + 63].reshape(-1, 21, 3)
            if side in SHIFT.get(name, {}):
                x, y, z, size = SHIFT[name][side]
                middle = hand[:, :1].mean(0, keepdims=True)
                hand += (hand[:, :1] - middle) * (size - 1) + [x, -y, -z / .62]
            if side in HOLD.get(name, {}):
                clip, other, frame = HOLD[name][side]
                keep(hand, best[clip, other, frame], side != other)
            if side in PATH.get(name, {}):
                # A clean movement with the shape that the text describes. The hand keeps what the recording says.
                for i in range(len(v)):
                    to = PATH[name][side](i)
                    if to and seen[i][side]:
                        hand[i] += [to[0], -to[1], -to[2] / .62] - hand[i, :1]
    return clips


def cover(name, n):
    return min(n - 1, COVER.get(name, n // 2 if n > 1 else 0))


def aim_of(text, sign):
    v = [0, 0, 0]
    for word in text.split():
        k = .5 if word[0] == '~' else 1
        for i, x in enumerate(WAY[word.lstrip('~')]):
            v[i] += x * k
    v[0] *= -sign
    return v


class Rules:
    def __init__(self):
        self.rows, self.free, self.squeeze = [], {}, None

    def value(self, r, hands, state, boxes, gap):
        """Error of a rule in every frame, in shoulder widths or in degrees over 200."""
        kind, side, at, w, *x = r
        if kind == 'twist':
            return torch.relu((hands[side].a[at, 0] * 57.3 - x[0]).abs() - 4) / 200
        p, elbow, ahead, palm, thumb = state[side][:5]
        sign = hands[side].sign

        def part(name, s, rows):
            points, out = PART[name]
            q = sum(state[s][0][rows, k] * v for k, v in points.items())
            return q + state[s][3][rows] * out * KNUCKLE
        if kind == 'body':
            name, where = x
            q = part(name, side, at)
            h = hands[side]
            head = where in HEAD
            goal = torch.tensor((HEAD if head else BODY)[where]) * torch.tensor([-sign, 1, 1])
            R, t = (h.HR, h.Ht) if head else (h.TR, h.Tt)
            goal = torch.einsum('nij,j->ni', R[at], goal) + t[at]
            skin = PART[name][1]
            d = look(h, boxes, gap, q, at)[0 if head else 1] - (.022 if skin == 0 else 0)
            return torch.sqrt((d * 1.6) ** 2 + ((q - goal) * .45).pow(2).sum(-1) + 1e-9)
        if kind == 'hands':
            name, other, there, far = x
            q, o = part(name, side, at), part(other, 1 - side, there)
            return torch.relu(torch.sqrt((q - o).pow(2).sum(-1) + 1e-9) - far)
        if kind == 'aim':
            what, goal = x
            v = {'palm': palm, 'hand': ahead, 'thumb': unit(p[:, 4] - p[:, 2]), 'index': unit(p[:, 8] - p[:, 5]), 'fingers': unit(p[:, 12] - p[:, 9]), 'pinky': unit(p[:, 20] - p[:, 17]),
                 'fore': unit(p[:, 0] - elbow)}[what][at]
            c = (v * unit(torch.tensor(goal))).sum(-1).clamp(-.9999, .9999)
            return torch.relu(torch.acos(c) * 57.3 - 12) / 200
        if kind == 'place':
            name, goal, mask = x
            return torch.sqrt((((part(name, side, at) - torch.tensor(goal)) * torch.tensor(mask)).pow(2).sum(-1)) + 1e-9)

    def aims(self, h, state):
        """Only the directions, for the first search."""
        total = torch.zeros(len(h.rows))
        hands = [h, h]
        for r in self.rows:
            if r[1] == h.side and r[0] in ('aim', 'twist'):
                e = self.value(r, hands, [state, state], None, None)
                total[r[2]] += e.pow(2).mul(r[3]) * 98
        return total

    def cost(self, hands, state, boxes, gap, late):
        total = 0
        for r in self.rows:
            e = self.value(r, hands, state, boxes, gap)
            total = total + ((e * 14).pow(2) * .5 * (e < .12) + (e * 23.5 - 1.41) * (e >= .12)).mul(r[3]).sum() * (1.4 if r[0] not in ('aim', 'twist') else 1.0)
        return total

    def report(self, hands, info, boxes, gap):
        info['rules'] = {}
        state = []
        for h in hands:
            if len(h.rows):
                p, elbow, ahead, palm, thumb, _ = h.pose()
                state.append((p, elbow, ahead, palm, thumb))
            else:
                state.append(None)
        for r, (c, text) in zip(self.rows, self.names):
            e = self.value(r, hands, state, boxes, gap)[r[3] > .9]
            worst = float(e.max()) if len(e) else 0
            show = '%s %.2f' % (text, worst) if r[0] not in ('aim', 'twist') else '%s %d°' % (text, worst * 200 + 12 if worst > 0 else 0)
            info['rules'].setdefault((c, r[1]), []).append('[' + show + ']')


def look(h, boxes, gap, q, at):
    class Some:
        HR, Ht, TR, Tt = h.HR[at], h.Ht[at], h.TR[at], h.Tt[at]
    return [x[:, 0] for x in gap(Some, boxes, q[:, None])]


def unit(v):
    return v / (v.pow(2).sum(-1, keepdim=True) + 1e-10).sqrt()


def spans(frames, n):
    """Weights for (first, last) or [moments]."""
    out = [0.] * n
    for f in frames if isinstance(frames, list) else [frames]:
        a, b = f if isinstance(f, tuple) else (f, f)
        for i in range(n):
            out[i] = max(out[i], 1 - max(a - i, i - b, 0) / 2.5)
    return out


def compile_rules(clips, hands):
    rules = Rules()
    rules.names = []
    for h in hands:
        rules.free[h.side] = {k: torch.ones(len(h.rows)) for k in ('place', 'depth', 'turn')}
    rules.squeeze = torch.full((len(hands[0].rows),), .012)

    def rows(c, side, frames, n):
        w = spans(frames, n)
        some = [(hands[side].index[(c, i)], w[i], i) for i in range(n) if w[i] > 0 and (c, i) in hands[side].index]
        return torch.tensor([s[0] for s in some], dtype=torch.long), torch.tensor([s[1] for s in some]), [s[2] for s in some]
    for c, clip in enumerate(clips):
        name, n = clip[0], len(clip[4])
        for frames, side, part, what, *more in TOUCH.get(name, []):
            at, w, which = rows(c, side, frames, n)
            if not len(at):
                continue
            w = w * (more[0] if more else 1)
            if what in HEAD or what in BODY:
                rules.rows.append(('body', side, at, w, part, what))
            else:
                other, far = what.rsplit(' ', 1)
                there = torch.tensor([hands[1 - side].index[(c, i)] for i in which])
                rules.rows.append(('hands', side, at, w, part, other, there, float(far)))
            rules.names.append((c, f'{part}>{what}'))
        for frames, side, what, where, *more in AIM.get(name, []):
            at, w, _ = rows(c, side, frames, n)
            if len(at):
                rules.rows.append(('aim', side, at, w * (more[0] if more else 1), what, [float(x) for x in aim_of(where, hands[side].sign)]))
                rules.names.append((c, f'{what}:{where}'))
                # The text is better than the recording.
                rules.free[side]['turn'][at] *= 1 - .7 * w * (more[0] if more else 1)
        for frames, side, part, goal, *more in PLACE.get(name, []):
            at, w, _ = rows(c, side, frames, n)
            if len(at):
                mask = [0. if g is None else 1. for g in goal]
                rules.rows.append(('place', side, at, w * (more[0] if more else 1), part, [0. if g is None else float(g) for g in goal], mask))
                rules.names.append((c, f'{part}@'))
        if name in TWIST:
            at, w, which = rows(c, 0, ALL, n)
            rules.rows.append(('twist', 0, at, w * .8, torch.tensor([float(TWIST[name](i)) for i in which])))
            rules.names.append((c, 'twist'))
            rules.free[0]['turn'][at] *= .1
        for side, what, much in FREE.get(name, []):
            at = [hands[side].index[(c, i)] for i in range(n) if (c, i) in hands[side].index]
            rules.free[side][what][at] *= much
        if name in SQUEEZE:
            at = [hands[0].index[(c, i)] for i in range(n) if (c, i) in hands[0].index]
            rules.squeeze[at] = SQUEEZE[name]
    return rules
