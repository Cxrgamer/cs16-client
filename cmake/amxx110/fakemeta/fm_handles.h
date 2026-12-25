// Android port: Pawn cells are 32 bits and engine pointers on ARM64 are not.
// Plugins receive typed handles instead. A handle of the wrong kind, an expired
// one or a made-up number resolves to NULL and is never dereferenced.
#ifndef CS16_FM_HANDLES_H
#define CS16_FM_HANDLES_H

#include <stdint.h>
#include <amtl/am-vector.h>

enum FmHandleKind
{
	FM_H_TRACE = 1,     // TraceResult
	FM_H_ENTITYSTATE,   // entity_state_t
	FM_H_USERCMD,       // usercmd_t
	FM_H_CLIENTDATA,    // clientdata_t
	FM_H_KEYVALUE,      // KeyValueData owned by the engine
	FM_H_KVWRAPPER,     // KVD_Wrapper made by create_kvd
	FM_H_INFOBUFFER,    // info key buffer
	FM_H_PSET           // visibility set
};

namespace fmh
{
	// Top four bits of a handle say which table it lives in.
	const uint32_t TAG_LENT = 0x40000000;    // pointer lent by the engine to a forward
	const uint32_t TAG_STABLE = 0x50000000;  // long lived, one handle per pointer
	const uint32_t TAG_OWNED = 0x60000000;   // create_tr2 / create_kvd
	const uint32_t TAG_MASK = 0xF0000000;
	const uint32_t LENT_SERIALS = 0x0FFFFFFF;
	const int LENT_SIZE = 8192;              // newest handles kept alive

	struct Lent
	{
		void *ptr;
		uint32_t serial;
		int kind;
	};

	struct Slot
	{
		void *ptr;
		uint32_t generation;
		int kind;
	};

	struct Store
	{
		Lent lent[LENT_SIZE];
		uint32_t serial;
		ke::Vector<Slot> stable;
		ke::Vector<Slot> owned;
	};

	inline Store &store()
	{
		static Store s; // static storage: the plain members start zeroed
		return s;
	}
}

inline cell FmLend(const void *ptr, int kind)
{
	if (!ptr)
		return 0;

	fmh::Store &s = fmh::store();
	s.serial = (s.serial + 1) & fmh::LENT_SERIALS;

	fmh::Lent &slot = s.lent[s.serial % fmh::LENT_SIZE];
	slot.ptr = const_cast<void *>(ptr);
	slot.serial = s.serial;
	slot.kind = kind;

	return static_cast<cell>(fmh::TAG_LENT | s.serial);
}

inline cell FmStable(const void *ptr, int kind)
{
	if (!ptr)
		return 0;

	fmh::Store &s = fmh::store();
	size_t i;
	for (i = 0; i < s.stable.length(); ++i)
	{
		if (s.stable[i].ptr == ptr && s.stable[i].kind == kind)
			return static_cast<cell>(fmh::TAG_STABLE | static_cast<uint32_t>(i));
	}

	fmh::Slot slot;
	slot.ptr = const_cast<void *>(ptr);
	slot.generation = 0;
	slot.kind = kind;
	s.stable.append(slot);

	return static_cast<cell>(fmh::TAG_STABLE | static_cast<uint32_t>(i));
}

inline cell FmOwn(void *ptr, int kind)
{
	fmh::Store &s = fmh::store();
	size_t i = 0;
	while (i < s.owned.length() && s.owned[i].ptr)
		++i;

	if (i > 0xFFFF)
		return 0;

	if (i == s.owned.length())
	{
		fmh::Slot slot;
		slot.ptr = nullptr;
		slot.generation = 0;
		slot.kind = 0;
		s.owned.append(slot);
	}

	s.owned[i].ptr = ptr;
	s.owned[i].kind = kind;

	return static_cast<cell>(fmh::TAG_OWNED | ((s.owned[i].generation & 0xFFF) << 16) | static_cast<uint32_t>(i));
}

inline void *FmResolve(cell handle, int kind)
{
	fmh::Store &s = fmh::store();
	const uint32_t h = static_cast<uint32_t>(handle);

	switch (h & fmh::TAG_MASK)
	{
	case fmh::TAG_LENT:
		{
			const uint32_t serial = h & fmh::LENT_SERIALS;
			const fmh::Lent &slot = s.lent[serial % fmh::LENT_SIZE];
			return (slot.serial == serial && slot.kind == kind) ? slot.ptr : nullptr;
		}
	case fmh::TAG_STABLE:
		{
			const size_t i = h & ~fmh::TAG_MASK;
			return (i < s.stable.length() && s.stable[i].kind == kind) ? s.stable[i].ptr : nullptr;
		}
	case fmh::TAG_OWNED:
		{
			const size_t i = h & 0xFFFF;
			if (i >= s.owned.length() || s.owned[i].kind != kind
				|| (s.owned[i].generation & 0xFFF) != ((h >> 16) & 0xFFF))
				return nullptr;
			return s.owned[i].ptr;
		}
	}

	return nullptr;
}

// Forgets a handle made by FmOwn and gives back its pointer, or NULL.
inline void *FmRelease(cell handle, int kind)
{
	if ((static_cast<uint32_t>(handle) & fmh::TAG_MASK) != fmh::TAG_OWNED)
		return nullptr;

	void *ptr = FmResolve(handle, kind);
	if (ptr)
	{
		fmh::Slot &slot = fmh::store().owned[static_cast<uint32_t>(handle) & 0xFFFF];
		slot.ptr = nullptr;
		slot.generation++;
	}

	return ptr;
}

// Native argument: 0 selects the module's own global object.
template <typename T>
inline T *FmArg(AMX *amx, cell handle, int kind, T *global, const char *what)
{
	if (!handle)
		return global;

	T *ptr = static_cast<T *>(FmResolve(handle, kind));
	if (!ptr)
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid or expired %s handle", what);

	return ptr;
}

inline char *FmInfoBuffer(AMX *amx, cell handle)
{
	char *buffer = static_cast<char *>(FmResolve(handle, FM_H_INFOBUFFER));
	if (!buffer)
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid info buffer handle");

	return buffer;
}

// Needs fm_tr.h (g_kvd_glb, KVD_Wrapper) to be included first.
inline KeyValueData *FmKeyValue(AMX *amx, cell handle)
{
	if (!handle)
		return &g_kvd_glb.kvd;

	if (KVD_Wrapper *wrapper = static_cast<KVD_Wrapper *>(FmResolve(handle, FM_H_KVWRAPPER)))
		return &wrapper->kvd;

	KeyValueData *kvd = static_cast<KeyValueData *>(FmResolve(handle, FM_H_KEYVALUE));
	if (!kvd)
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid or expired KeyValueData handle");

	return kvd;
}

#endif // CS16_FM_HANDLES_H
