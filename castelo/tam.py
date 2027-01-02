"onde e de que tamanho cada animal aparece: os grandes pisam o chao da floresta, os pequenos flutuam mais perto"
G=dict(cervo=(1.80,-38),corca=(1.55,-42),cavalo=(1.95,-34),cabra=(1.35,-38),javali=(1.40,-36)); P_=dict(lontra=(1.05,-40),terrier=(.96,-40),lebre=(.98,-28),raposa=(1.10,-28),gato=(1.02,-46),fenix=(1.10,-56),cisne=(1.05,-32),lince=(1.10,-38),doninha=(1.0,-30))
def de(b):
    if b in G: a,g=G[b]; return (.56,2.0,.10+a*.50),a,g
    a,g=P_[b]; return (.60,1.35,1.28),a,g
if __name__=='__main__':
    import sys; n=sys.argv[1]; print(('patrono_grande' if n[8:] in G else 'patrono_pequeno') if n.startswith('patrono:') else n)
