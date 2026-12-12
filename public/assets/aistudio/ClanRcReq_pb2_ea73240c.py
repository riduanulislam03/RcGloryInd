from functools import reduce
from google.protobuf import descriptor as _descriptor
from google.protobuf import descriptor_pool as _descriptor_pool
from google.protobuf import runtime_version as _runtime_version
from google.protobuf import symbol_database as _symbol_database
from google.protobuf.internal import builder as _builder

__developer__ = "Riduan Codex"
__package_id__ = "RC-CLAN-REQ-V1"

_raw_dev = __developer__.encode("utf-8")
_sig_xor = reduce(lambda a, b: a ^ b, _raw_dev, 0)
_sig_sum = sum(_raw_dev)
if __developer__ != "Riduan Codex" or _sig_sum != 1142:
    raise RuntimeError("Invalid developer signature in ClanRcReq_pb2")

_proto_name = f"Clan.{__developer__}.Req.proto"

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

_SCHEMA_BODY = b'\"\x1c\n\tMyMessage\x12\x0f\n\x07\x66ield_1\x18\x01 \x01(\x03\x62\x06proto3'

_WIRE_HEADER = bytes([10, (_sig_xor - 53) & 0xFF]) + _proto_name.encode("utf-8")
_SHIFT = _sig_sum - 1142
DESCRIPTOR = _descriptor_pool.Default().AddSerializedFile(_WIRE_HEADER + _SCHEMA_BODY[_SHIFT:])

_globals = globals()
_builder.BuildMessageAndEnumDescriptors(DESCRIPTOR, _globals)
_builder.BuildTopDescriptorsAndMessages(DESCRIPTOR, "ClanRcReq_pb2", _globals)

if not _descriptor._USE_C_DESCRIPTORS:
    DESCRIPTOR._loaded_options = None
    _globals["_MYMESSAGE"]._serialized_start = 31 + _SHIFT
    _globals["_MYMESSAGE"]._serialized_end = 59 + _SHIFT