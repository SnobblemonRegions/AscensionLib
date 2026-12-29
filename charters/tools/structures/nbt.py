"""A minimal NBT writer (gzip, big endian) for vanilla structure templates. No third-party dependency."""
import gzip
import struct


class Byte(int):
    """A TAG_Byte (a plain Python int is a TAG_Int)."""


class Long(int):
    pass


class Float(float):
    pass


class Double(float):
    pass


class IntList(list):
    """A TAG_List of TAG_Int."""


def _tag_id(v):
    if isinstance(v, bool):
        return 1
    if isinstance(v, Byte):
        return 1
    if isinstance(v, Long):
        return 4
    if isinstance(v, int):
        return 3
    if isinstance(v, Float):
        return 5
    if isinstance(v, (Double, float)):
        return 6
    if isinstance(v, str):
        return 8
    if isinstance(v, (list, tuple)):
        return 9
    if isinstance(v, dict):
        return 10
    raise TypeError(f'no NBT type for {type(v)}')


def _str(s):
    data = s.encode('utf-8')
    return struct.pack('>H', len(data)) + data


def _payload(v):
    t = _tag_id(v)
    if t == 1:
        return struct.pack('>b', int(v))
    if t == 3:
        return struct.pack('>i', v)
    if t == 4:
        return struct.pack('>q', v)
    if t == 5:
        return struct.pack('>f', v)
    if t == 6:
        return struct.pack('>d', v)
    if t == 8:
        return _str(v)
    if t == 9:
        items = list(v)
        if not items:
            return struct.pack('>bi', 0, 0)
        inner = _tag_id(items[0])
        assert all(_tag_id(i) == inner for i in items), 'a list holds one type'
        return struct.pack('>bi', inner, len(items)) + b''.join(_payload(i) for i in items)
    if t == 10:
        out = b''
        for key, val in v.items():
            out += struct.pack('>b', _tag_id(val)) + _str(key) + _payload(val)
        return out + b'\x00'
    raise AssertionError(t)


def dumps(root):
    """The gzip of a root compound named ''."""
    raw = struct.pack('>b', 10) + _str('') + _payload(root)
    return gzip.compress(raw, 9, mtime=0)                    # mtime 0: the same input is the same bytes
