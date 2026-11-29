import json
L=json.load(open('/home/claude/w/changelog.json',encoding='utf-8'))
open('/home/claude/w/pkg/www/changelog.js','w',encoding='utf-8').write('window.CHANGELOG='+json.dumps(L,ensure_ascii=False)+';\n')
H={'neu':'Neu','besser':'Verbessert','fix':'Behoben'}
m='# Änderungen\n\nQuelle: `changelog.json`. Daraus entstehen `changelog.js` (Anzeige in den Einstellungen) und diese Datei (`python3 gen_changelog.py`).\n'
for e in L:
    m+='\n## %s (%s)\n'%(e['v'],e['d'])
    for k in H:
        if e.get(k):m+='\n**%s**\n'%H[k]+''.join('- %s\n'%x for x in e[k])
open('/mnt/user-data/outputs/doku/CHANGELOG.md','w',encoding='utf-8').write(m)
