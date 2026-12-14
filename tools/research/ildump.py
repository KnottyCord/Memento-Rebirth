# Dump IL of every method in a .NET assembly, with strings and call targets resolved.
# usage: python3 -I ildump.py Assembly.dll > out.txt
import sys, dnfile
from dncil.cil.body import CilMethodBody
from dncil.cil.body.reader import CilMethodBodyReaderBase
from dncil.clr.token import Token, StringToken

class R(CilMethodBodyReaderBase):
    def __init__(s, pe, rva): s.pe, s.off = pe, pe.get_offset_from_rva(rva)
    def read(s, n): b = s.pe.get_data(s.pe.get_rva_from_offset(s.off), n); s.off += n; return b
    def tell(s): return s.off
    def seek(s, o): s.off = o; return o

pe = dnfile.dnPE(sys.argv[1]); md = pe.net.mdtables

def tname(tbl, i):
    try:
        if tbl == 'MethodDef':
            m = md.MethodDef[i - 1]; return f"{owner.get(i, '?')}::{m.Name}"
        if tbl == 'MemberRef':
            m = md.MemberRef[i - 1]; c = m.Class.row
            cn = getattr(c, 'TypeName', getattr(c, 'Name', '?')); return f"{cn}::{m.Name}"
        if tbl == 'Field':
            return f"field {md.Field[i - 1].Name}"
        if tbl == 'TypeRef': return md.TypeRef[i - 1].TypeName
        if tbl == 'TypeDef': return md.TypeDef[i - 1].TypeName
    except Exception: pass
    return f"{tbl}[{i}]"

owner = {}
for t in md.TypeDef:
    for ml in t.MethodList: owner[ml.row_index] = f"{t.TypeNamespace}.{t.TypeName}"
tables = {0x06: 'MethodDef', 0x0A: 'MemberRef', 0x04: 'Field', 0x01: 'TypeRef', 0x02: 'TypeDef', 0x2B: 'MethodSpec'}

for i, m in enumerate(md.MethodDef, 1):
    if not m.Rva: continue
    try: body = CilMethodBody(R(pe, m.Rva))
    except Exception: continue
    print(f"\n### {owner.get(i,'?')}::{m.Name}")
    for ins in body.instructions:
        op = ins.operand; s = ''
        if isinstance(op, StringToken):
            s = repr(pe.net.user_strings.get(op.rid).value)
        elif isinstance(op, Token):
            s = tname(tables.get(op.table, hex(op.table)), op.rid)
        elif op is not None: s = str(op)
        print(f"  {ins.offset:05x} {ins.opcode.name} {s}")
