#ifndef CS16_PDATA_MAP_H
#define CS16_PDATA_MAP_H

// What a private field holds, so a native never treats a pointer as a number.
enum Cs16PdataKind
{
	CS16_PD_VALUE,
	CS16_PD_CHARS,
	CS16_PD_CHARPTR,
	CS16_PD_POINTER,
	CS16_PD_EDICT,
	CS16_PD_EHANDLE
};

struct Cs16PdataEntry
{
	const char *classname;
	const char *member;
	int pcOffset;    // bytes, i386 Linux layout used by plugins
	int offset;      // bytes, layout of the game library in this APK
	int pcSize;      // size of one element on PC
	int size;        // size of one element here
	int count;
	Cs16PdataKind kind;
};

extern const Cs16PdataEntry cs16_pdata_entries[];
extern const int cs16_pdata_count;

#endif
