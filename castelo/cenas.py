from cenas_base import *
from cenas2 import *; U.update({k:v for k,v in globals().items() if k in DOIS})
import cenas3; U.update({k:getattr(cenas3,k) for k in [*cenas3.TRES,'petrificus_totalus','stupefy','flipendo','sectumsempra','expelliarmus'] if hasattr(cenas3,k)})
if __name__=='__main__':
    pct,spp,th,out=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]; import lib as L_
    for n in sys.argv[5:]:
        try:
            s=reset(640,800,pct,spp); s.render.threads=th; s.cycles.volume_biased=True; s.cycles.volume_step_rate=2.0; s.cycles.volume_max_steps=80; K._au.clear(); L_._tree.clear() if hasattr(L_,'_tree') else None; O._e.clear(); O.mats(); CENA[0]=n; R.seed(len(n)*7+ord(n[0])); U[n](); [setattr(l_,'visible_glossy',False) for l_ in bpy.context.scene.objects if l_.type=='LIGHT' and n in('protego','salvio_hexia','muffliato','protego_totalum','repello_muggletum')]; render(f'{out}/{n}.png'); brilho_lente(f'{out}/{n}.png'); confere(n,f'{out}/{n}.png')
        except Exception as e: import traceback; traceback.print_exc(); print('ERRO',n,repr(e))
