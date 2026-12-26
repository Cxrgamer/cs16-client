// Fakemeta's side of fm_share.h.
#include "fakemeta_amxx.h"
#include "fm_tr.h"
#include "fm_handles.h"
#include "fm_share.h"

static_assert(int(CS16_FM_TRACE) == int(FM_H_TRACE) && int(CS16_FM_KEYVALUE) == int(FM_H_KEYVALUE), "handle kinds differ");

static cell ShareLend(const void *ptr, int kind)
{
	return FmLend(ptr, kind);
}

static void *ShareResolve(cell handle, int kind)
{
	// create_kvd handles count as KeyValueData too.
	if (kind == FM_H_KEYVALUE)
	{
		if (KVD_Wrapper *wrapper = static_cast<KVD_Wrapper *>(FmResolve(handle, FM_H_KVWRAPPER)))
			return &wrapper->kvd;
	}
	return FmResolve(handle, kind);
}

void FmShareRegister()
{
	static Cs16FmHandles api = { ShareLend, ShareResolve };
	MF_RegisterFunction(&api, CS16_FM_HANDLES_API);
}
