"""What the texts of the catalog say about every hand, in numbers. hands_fit.py and body_fit.py follow it.

A shape has five letters, from the thumb to the pinky: s straight, c closed, n closed with the nails in view, e folded as
in the letter E, g claw, v curved, o round, b together in a bud, f straight but pointing to the front, d hanging, h holding
the other hand, t as in the T, k and q the two legs that walk, - whatever was recorded. Then come the options:
over=2 the thumb crosses in front of the closed fingers and rests on that one, under the thumb of the T, tuck the thumb
against the palm, meet=8,12 the tip of the thumb touches those points, join=1,2 these fingers and the next ones go side
by side (0 is the thumb), apart the straight or curved fingers do not touch, cross the index in front of the middle finger.
"""
SHAPES = {
    'A': 'snnnn', 'B': '-ssss tuck join=1,2,3', 'C': '-vvvv join=1,2,3', 'D': '-sooo meet=12,16', 'E': '-eeee tuck meet=12',
    'F': '--sss meet=7 join=2,3', 'G': 'ssccc', 'H': 'ssscc join=1', 'I': '-cccs over=2', 'K': '-sfcc meet=10', 'L': 'ssccc',
    'M': '-dddc tuck join=1,2', 'N': '-ddcc tuck join=1', 'O': '-oooo meet=8,12', 'Q': 'ggccc', 'R': '-sscc over=3 cross', 'S': '-cccc over=2',
    'T': '-tccc under', 'U': '-sscc over=3 join=1', 'V': '-sscc over=3 apart', 'W': '-sssc over=4 apart', 'Y': 'scccs',
    '1': '-sccc over=2', '3': '-sssc over=4 join=1,2', '4': '-ssss tuck apart', '5': 'sssss apart',
    'thumb': 'scccc', 'flat': '-ssss join=1,2,3', 'flat thumb': 'sssss join=1,2,3', 'bud': '-bbbb meet=8,12', 'julio': 'ssccs',
    'hold': '-hhhh join=1,2,3', 'curved': '-vvvv', 'pinch': '---cc', 'beak': '--ccc', 'shrimp': '--sss', 'ring': '----- meet=8',
    'two': '-sscc join=1', 'walk': '-kqcc tuck', 'mañana': 's-ccc', 'cook': 's----', 'middle': '-sfss',
    'I bent': '-cccg over=2', 'around': '-cccc tuck meet=13', 'whiskers': 'svvvv apart',
}

# The hand of the letters and numbers.
LETTERS = {'L_' + k: k for k in 'ABCDEFGHIKLMNOQRSTUVWY'}
LETTERS.update({'L_J': 'I', 'L_NN': 'N', 'L_P': 'K', 'L_X': 'Q', 'L_Z': '1', 'N_1': '1', 'N_2': 'V', 'N_3': 'W', 'N_4': '4', 'N_5': '5', 'N_6': 'thumb',
                'N_7': 'L', 'N_8': 'H apart'})
LETTERS['N_9'] = [(9, 11, 'B'), (15, 17, 'around')]
SHAPES['H apart'] = 'ssscc apart'

# Words: the right hand and the left one. A tuple says in which frames (of 30) a hand has a shape.
WORDS = {
    'yo': ['1'], 'nosotros': ['1'], 'mama': ['U'], 'papa': ['K'], 'hijo': [[(0, 14, '5'), (20, 29, 'bud')]],
    'hija': [[(0, 3, '5'), (8, 12, 'bud'), (17, 29, '1')]], 'esposo': [[(3, 26, 'hold')], [(3, 26, 'hold')]],
    'esposa': [[(0, 9, 'hold'), (14, 29, '1')], [(0, 10, 'hold')]], 'si': [[(0, 4, 'I'), (8, 9, 'I bent'), (13, 17, 'I'), (21, 22, 'I bent'), (26, 29, 'I')]], 'no': ['pinch'], 'bien': ['flat'], 'mal': ['flat'],
    'pregunta': ['K'], 'duda': ['D', 'D'], 'como': ['curved', 'curved'], 'cuantos': [[(0, 7, 'S'), (11, 24, '5'), (29, 29, 'S')]],
    'por_que': [[(0, 10, 'flat'), (17, 29, '1')], 'S'], 'para_que': ['1'], 'hoy': ['thumb'], 'ahora': ['flat', 'flat'], 'ayer': ['thumb'],
    'manana': ['mañana'], 'siempre': ['thumb'], 'nunca': ['U'], 'lunes': ['L'], 'martes': ['H'], 'miercoles': ['3'], 'jueves': ['I'],
    'viernes': ['V'], 'sabado': ['S'], 'domingo': ['D'], 'comer': ['bud'], 'beber': ['Y'], 'cocinar': ['cook', 'flat thumb'], 'dormir': ['1'],
    'descansar': [[(0, 13, '5'), (20, 29, 'curved')], 'curved'], 'caminar': ['walk'], 'correr': ['S', 'S'], 'ir': ['flat', 'flat'],
    'estudiar': ['flat', 'flat'], 'trabajar': ['S', 'S'], 'recibir': ['1', '1'], 'interpretar': ['I', 'I'], 'perro': ['pinch'], 'gato': ['whiskers'],
    'pollo': ['beak'], 'abeja': ['two', [(0, 13, 'two')]], 'camaron': ['shrimp'], 'frio': ['Q', 'Q'], 'caliente': ['C'], 'cansado': ['5', '5'],
    'confundido': ['5', '5'], 'enfermo': ['L', 'S'], 'dolor': ['ring'], 'rapido': ['R'], 'lento': ['L', 'L'], 'enero': ['E'], 'febrero': ['F'],
    'marzo': ['3'], 'abril': ['thumb'], 'mayo': ['3'], 'junio': ['I'], 'julio': ['julio'], 'agosto': ['thumb'], 'septiembre': ['S'],
    'octubre': ['O'], 'noviembre': ['two'], 'diciembre': ['D'], 'doctor': ['middle', 'S'], 'hospital': ['two', 'S'], 'farmacia': ['F', 'S'],
    'ambulancia': ['flat thumb', '1'], 'emergencia': ['E', 'E'],
}


def phases(name, side):
    """List of (first frame, last frame, shape) for a clip and a side: 0 is the right hand."""
    if name[:2] != 'W_':
        hands = [LETTERS[name]] if name in LETTERS else []
    else:
        hands = WORDS[name[2:]]
    if side >= len(hands):
        return []
    return [(0, 9999, hands[side])] if isinstance(hands[side], str) else hands[side]


def weights(name, side, n):
    """For every phase, how much it counts in each frame. Between two phases, the recording decides."""
    for first, last, shape in phases(name, side):
        yield shape, [max(0., 1 - max(first - i, i - last, 0) / 3) for i in range(n)]


def parse(shape):
    word, *options = SHAPES[shape].split()
    out = {'fingers': word, 'over': 0, 'under': 'under' in options, 'tuck': 'tuck' in options, 'apart': 'apart' in options, 'cross': 'cross' in options, 'meet': (), 'join': ()}
    for o in options:
        if '=' in o:
            key, v = o.split('=')
            out[key] = int(v) if key == 'over' else tuple(int(x) for x in v.split(','))
    return out
