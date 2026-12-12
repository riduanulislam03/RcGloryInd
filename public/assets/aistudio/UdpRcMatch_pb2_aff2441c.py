from functools import reduce
from google.protobuf import descriptor as _descriptor
from google.protobuf import descriptor_pool as _descriptor_pool
from google.protobuf import runtime_version as _runtime_version
from google.protobuf import symbol_database as _symbol_database
from google.protobuf.internal import builder as _builder

__developer__ = "Riduan Codex"
__package_id__ = "RC-UDP-MATCH-V1"

_raw_dev = __developer__.encode("utf-8")
_sig_xor = reduce(lambda a, b: a ^ b, _raw_dev, 0)
_sig_sum = sum(_raw_dev)
_proto_name = f"Udp.{__developer__}.Match.proto"

try:
    _runtime_version.ValidateProtobufRuntimeVersion(
        _runtime_version.Domain.PUBLIC,
        7,
        35,
        1,
        "",
        _proto_name,
    )
except Exception:
    pass

_sym_db = _symbol_database.Default()

_SCHEMA_BODY = (
    b'\"\xec\x01\n\rStartUDPMatch'
    b'\x12$\n\x04main\x18\x02 \x01(\x0b\x32\x16.StartUDPMatch.nested1'
    b'\x1a\xb4\x01\n\x07nested1'
    b'\x12\x33\n\x0bregion_list\x18\x07 \x03(\x0b\x32\x1e.StartUDPMatch.nested1.nested2'
    b'\x12\x36\n\x0e\x63lient_version\x18\x0c \x01(\x0b\x32\x1e.StartUDPMatch.nested1.nested3'
    b'\x1a\x19\n\x07nested2\x12\x0e\n\x06region\x18\x03 \x01(\t'
    b'\x1a!\n\x07nested3\x12\x16\n\x0eremote_version\x18\x08 \x01(\tb\x06proto3'
)

_WIRE_HEADER = bytes([10, (_sig_xor - 52) & 0xFF]) + _proto_name.encode("utf-8")
_SHIFT = _sig_sum - 1142
DESCRIPTOR = _descriptor_pool.Default().AddSerializedFile(_WIRE_HEADER + _SCHEMA_BODY[_SHIFT:])

_globals = globals()
_builder.BuildMessageAndEnumDescriptors(DESCRIPTOR, _globals)
_builder.BuildTopDescriptorsAndMessages(DESCRIPTOR, "UdpRcMatch_pb2", _globals)

if not _descriptor._USE_C_DESCRIPTORS:
    DESCRIPTOR._loaded_options = None
    _globals["_STARTUDPMATCH"]._serialized_start = 33 + _SHIFT
    _globals["_STARTUDPMATCH"]._serialized_end = 269 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1"]._serialized_start = 89 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1"]._serialized_end = 269 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1_NESTED2"]._serialized_start = 209 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1_NESTED2"]._serialized_end = 234 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1_NESTED3"]._serialized_start = 236 + _SHIFT
    _globals["_STARTUDPMATCH_NESTED1_NESTED3"]._serialized_end = 269 + _SHIFT