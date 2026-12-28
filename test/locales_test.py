"""Check all four app locales, including optional verification of a built APK."""
import os, re, subprocess, sys, xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parents[1]
res = root/'app/src/main/res'
ns = '{http://schemas.android.com/apk/res/android}'
tags = [x.get(ns+'name') for x in ET.parse(res/'xml/locale_config.xml').getroot()]
assert tags == ['ja', 'en', 'zh-Hans', 'zh-Hant']
assert ET.parse(root/'app/src/main/AndroidManifest.xml').find('application').get(ns+'localeConfig') == '@xml/locale_config'
locales = ['ja','en','zh','b+zh+Hant']
def table(file):
    entries = list(ET.parse(file).getroot())
    data = {e.get('name'): e.text for e in entries}
    assert len(data) == len(entries) and all((s or '').strip() for s in data.values())
    return data
translations = {k:{} for k in locales}
for module in ('app',):
    directory = root/module/'src/main/res'
    default = table(directory/'values/strings.xml')
    for code in locales:
        actual = table(directory/('values-'+code)/'strings.xml')
        assert default.keys() == actual.keys(), (code, default.keys() ^ actual.keys())
        if code == 'en': assert actual == default
        for name, value in actual.items():
            slots = lambda item: sorted(re.findall(r'%\d+\$[ds]',item))
            assert slots(value) == slots(default[name]), (code, name)
        translations[code].update(actual)
source = '\n'.join(p.read_text() for p in (root/'app/src/main/java/local/shadefold').glob('*.kt'))
refs = set(re.findall(r'\bR\.string\.(\w+)', source)) | {"app_name"}
assert refs == set(table(res/'values/strings.xml'))
assert [translations[k]['app_name'] for k in locales] == ['通知をたたむ','Collapse Notifications','自动折叠通知','自動收合通知']
print('PASS',len(refs),'strings in all four locales')
if len(sys.argv)>1:
    bt = Path(os.environ.get('ANDROID_HOME',Path.home()/'Library/Android/sdk'))/'build-tools/36.0.0'
    def dump(*args):
        return subprocess.check_output([bt/'aapt2','dump',args[0],sys.argv[1],*args[1:]],text=True)
    assert 'android:localeConfig' in dump('xmltree','--file','AndroidManifest.xml')
    spec=dump('xmltree','--file','res/xml/locale_config.xml')
    assert [t for t in re.findall(r'Raw: "([^"]+)"',spec)]==tags
    compiled=dump('resources')
    for key in sorted(refs):
        block=re.search(r'\bstring/'+key+r'\n((?: +\(.*\).*\n)+)',compiled)
        assert block,key
        for code in locales:
            expected = translations[code][key]
            assert ('('+code+') "'+expected+'"') in block[1],(code,key,block[1])
    print('PASS compiled language list, manifest and localized UI texts')
