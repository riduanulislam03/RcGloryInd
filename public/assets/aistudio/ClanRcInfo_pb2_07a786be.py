from functools import reduce
from google.protobuf import descriptor as _descriptor
from google.protobuf import descriptor_pool as _descriptor_pool
from google.protobuf import runtime_version as _runtime_version
from google.protobuf import symbol_database as _symbol_database
from google.protobuf.internal import builder as _builder

__developer__ = "Riduan Codex"
__package_id__ = "RC-CLAN-INFO-V1"

_raw_dev = __developer__.encode("utf-8")
_sig_xor = reduce(lambda a, b: a ^ b, _raw_dev, 0)
_sig_sum = sum(_raw_dev)
if __developer__ != "Riduan Codex" or _sig_sum != 1142:
    raise RuntimeError("Invalid developer signature in ClanRcInfo_pb2")

_proto_name = f"Clan.{__developer__}.Info.proto"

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
    b'\"+\n\x08GuildReq\x12\x0f\n\x07guildId\x18\x01 \x01(\x03\x12\x0e\n\x06garena\x18\x02 \x01(\x05'
    b'\"\xbf\x02\n\tGuildInfo\x12\x0e\n\x06\x63lanId\x18\x01 \x01(\x04\x12\x10\n\x08\x63lanName\x18\x02 \x01(\t\x12\x12\n\ncaptainUid\x18\x04 \x01(\x04\x12\x11\n\tclanLevel\x18\x05 \x01(\r\x12\x10\n\x08\x63\x61pacity\x18\x06 \x01(\r\x12\x11\n\tmemberNum\x18\x07 \x01(\r\x12\x16\n\x0e\x61pprovalMethod\x18\t \x01(\r\x12\x13\n\x0b\x64\x65scription\x18\x0b \x01(\t\x12\x0e\n\x06slogan\x18\x0c \x01(\t\x12\x0e\n\x06region\x18\r \x01(\t\x12\r\n\x05\x62\x61\x64ge\x18\x14 \x01(\r\x12\x13\n\x0bhonorPoints\x18\' \x01(\r\x12\x12\n\nlastActive\x18( \x01(\r\x12\x10\n\x08\x63reateAt\x18, \x01(\r\x12\x15\n\rtotalActivity\x18$ \x01(\r\x12\x16\n\x0eweeklyActivity\x18% \x01(\r'
    b'\"\xef\x01\n\x0fMemberBasicInfo\x12\x0b\n\x03uid\x18\x01 \x01(\x04\x12\x13\n\x0b\x61\x63\x63\x6funtType\x18\x02 \x01(\r\x12\x10\n\x08nickname\x18\x03 \x01(\t\x12\x0e\n\x06region\x18\x05 \x01(\t\x12\r\n\x05level\x18\x06 \x01(\r\x12\x0b\n\x03\x65xp\x18\x07 \x01(\r\x12\x0c\n\x04rank\x18\x0e \x01(\r\x12\x12\n\nrankPoints\x18\x0f \x01(\r\x12\r\n\x05liked\x18\x15 \x01(\r\x12\x13\n\x0blastLoginAt\x18\x18 \x01(\x03\x12\x0e\n\x06\x63sRank\x18\x1e \x01(\r\x12\x14\n\x0c\x63sRankPoints\x18\x1f \x01(\r\x12\x10\n\x08seasonId\x18\x14 \x01(\r'
    b'\"\xa7\x01\n\x0bMemberEntry\x12#\n\tbasicInfo\x18\x01 \x01(\x0b\x32\x10.MemberBasicInfo\x12\x0e\n\x06\x63lanId\x18\x03 \x01(\r\x12\x0c\n\x04role\x18\x04 \x01(\r\x12\x10\n\x08joinTime\x18\x05 \x01(\r\x12\x16\n\x0eweeklyActivity\x18\n \x01(\r\x12\x15\n\rtotalActivity\x18\x0b \x01(\r\x12\x14\n\x0c\x63ontribution\x18\r \x01(\r'
    b'\"K\n\x0b\x41\x63tivityLog\x12\x0b\n\x03uid\x18\x01 \x01(\x04\x12\x0e\n\x06points\x18\x02 \x01(\r\x12\x0c\n\x04type\x18\x03 \x01(\r\x12\x11\n\ttimestamp\x18\x04 \x01(\r'
    b'\"\x8b\x01\n\x11GuildInfoResponse\x12\x1d\n\tguildInfo\x18\x01 \x01(\x0b\x32\n.GuildInfo\x12\x1d\n\x07members\x18\x02 \x03(\x0b\x32\x0c.MemberEntry\x12\"\n\x0c\x61\x63tivityLogs\x18\x03 \x03(\x0b\x32\x0c.ActivityLog\x12\x14\n\x0cnextRewardAt\x18\x04 \x01(\rb\x06proto3'
)

_WIRE_HEADER = bytes([10, (_sig_xor - 52) & 0xFF]) + _proto_name.encode("utf-8")
_SHIFT = _sig_sum - 1142
DESCRIPTOR = _descriptor_pool.Default().AddSerializedFile(_WIRE_HEADER + _SCHEMA_BODY[_SHIFT:])

_globals = globals()
_builder.BuildMessageAndEnumDescriptors(DESCRIPTOR, _globals)
_builder.BuildTopDescriptorsAndMessages(DESCRIPTOR, "ClanRcInfo_pb2", _globals)

if not _descriptor._USE_C_DESCRIPTORS:
    DESCRIPTOR._loaded_options = None
    _globals["_GUILDREQ"]._serialized_start = 32 + _SHIFT
    _globals["_GUILDREQ"]._serialized_end = 75 + _SHIFT
    _globals["_GUILDINFO"]._serialized_start = 78 + _SHIFT
    _globals["_GUILDINFO"]._serialized_end = 397 + _SHIFT
    _globals["_MEMBERBASICINFO"]._serialized_start = 400 + _SHIFT
    _globals["_MEMBERBASICINFO"]._serialized_end = 639 + _SHIFT
    _globals["_MEMBERENTRY"]._serialized_start = 642 + _SHIFT
    _globals["_MEMBERENTRY"]._serialized_end = 809 + _SHIFT
    _globals["_ACTIVITYLOG"]._serialized_start = 811 + _SHIFT
    _globals["_ACTIVITYLOG"]._serialized_end = 886 + _SHIFT
    _globals["_GUILDINFORESPONSE"]._serialized_start = 889 + _SHIFT
    _globals["_GUILDINFORESPONSE"]._serialized_end = 1028 + _SHIFT