// Trace and KeyValueData handles shared between Fakemeta and Ham Sandwich, so
// that a handle from a Ham forward works with get_tr2/get_kvd and the other way
// round. Include amxxmodule.h first.
#ifndef CS16_FM_SHARE_H
#define CS16_FM_SHARE_H

#define CS16_FM_HANDLES_API "cs16.fakemeta.handles"

enum
{
	CS16_FM_TRACE = 1,    // FM_H_TRACE
	CS16_FM_KEYVALUE = 5  // FM_H_KEYVALUE
};

struct Cs16FmHandles
{
	cell (*lend)(const void *ptr, int kind);
	void *(*resolve)(cell handle, int kind);
};

void FmShareRegister(); // Fakemeta, at attach

#endif // CS16_FM_SHARE_H
