import gzip, struct, sys
def s(x): b=x.encode(); return struct.pack('>H',len(b))+b
def named(t,name,payload): return bytes([t])+s(name)+payload
def i(v): return struct.pack('>i',v)
def lst(t,items): return bytes([t])+i(len(items))+b''.join(items)
def comp(fields): return b''.join(fields)+b'\x00'
# palette: [{Name:"minecraft:air"}]
palette=lst(10,[comp([named(8,'Name',s('minecraft:air'))])])
blocks=lst(10,[comp([named(9,'pos',lst(3,[i(0),i(0),i(0)])),named(3,'state',i(0))])])
root=named(10,'',comp([
  named(3,'DataVersion',i(3955)),
  named(9,'size',lst(3,[i(1),i(1),i(1)])),
  named(9,'palette',palette),
  named(9,'blocks',blocks),
  named(9,'entities',lst(10,[])),
]))
with gzip.GzipFile(sys.argv[1],'wb',mtime=0) as f: f.write(root)
