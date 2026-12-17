// Simulates the libmtp interface used in MTP.swift. Never linked into the application.
#include <libmtp.h>
#include <assert.h>
#include <string.h>
#include <stdlib.h>
#include <unistd.h>
static LIBMTP_mtpdevice_t dev;
static LIBMTP_devicestorage_t store;
static LIBMTP_file_t nodes[128];
static unsigned char *contents[128];
static int length=0;
void LIBMTP_Init(void){}
LIBMTP_error_number_t LIBMTP_Detect_Raw_Devices(LIBMTP_raw_device_t **out, int *count) {
    *out=calloc(1,sizeof(**out)); *count=1;
    (*out)->device_entry.vendor_id=0x18d1;
    (*out)->device_entry.product_id=0x4ee1;
    return 0;
}
uint32_t LIBMTP_Create_Folder(LIBMTP_mtpdevice_t*d,char*name,uint32_t p,uint32_t s) {
    assert(length<127);
    LIBMTP_file_t *item=&nodes[++length];
    item->item_id=length; item->filename=strdup(name); item->parent_id=p;
    item->storage_id=s; item->filetype=LIBMTP_FILETYPE_FOLDER; return length;
}
LIBMTP_mtpdevice_t *LIBMTP_Open_Raw_Device_Uncached(LIBMTP_raw_device_t *raw){
    store.id=0x10001; store.MaxCapacity=128000000000ULL; store.FreeSpaceInBytes=54000000000ULL; dev.storage=&store;
    if(!length) {
        LIBMTP_Create_Folder(&dev,"Music",0,store.id);
        LIBMTP_Create_Folder(&dev,"DCIM",0,store.id);
        LIBMTP_Create_Folder(&dev,"Camera",2,store.id);
        LIBMTP_Create_Folder(&dev,"Download",0,store.id);
    }
    return &dev;
}
void LIBMTP_Release_Device(LIBMTP_mtpdevice_t*d){}
char *LIBMTP_Get_Modelname(LIBMTP_mtpdevice_t*d){return strdup("Pixel 7");}
int LIBMTP_Get_Storage(LIBMTP_mtpdevice_t*d,int sort){return 0;}
void LIBMTP_Clear_Errorstack(LIBMTP_mtpdevice_t*d){}
int LIBMTP_Get_Children(LIBMTP_mtpdevice_t*d,uint32_t s,uint32_t p,uint32_t **out){
    assert(s==store.id); assert(p);
    if(p==0xffffffff) p=0;
    *out=calloc(length,sizeof(uint32_t)); int n=0;
    for(int i=1;i<=length;i++) if(nodes[i].parent_id==p) (*out)[n++]=i;
    return n;
}
LIBMTP_file_t *LIBMTP_new_file_t(void){return calloc(1,sizeof(LIBMTP_file_t));}
void LIBMTP_destroy_file_t(LIBMTP_file_t *f){free(f->filename); free(f);}
LIBMTP_file_t *LIBMTP_Get_Filemetadata(LIBMTP_mtpdevice_t*d,uint32_t id){
    assert(id>0 && id<=length);
    LIBMTP_file_t *ret=LIBMTP_new_file_t();
    *ret=nodes[id]; ret->filename=strdup(nodes[id].filename); return ret;
}
int LIBMTP_Send_File_From_File_Descriptor(LIBMTP_mtpdevice_t*d,int fd,LIBMTP_file_t*f,LIBMTP_progressfunc_t cb,const void*ctx){
    assert(f->storage_id==store.id && f->parent_id!=0xffffffffu);
    for(int i=1;i<=length;i++) assert(f->parent_id!=nodes[i].parent_id || strcasecmp(f->filename,nodes[i].filename));
    assert(length<127);
    f->item_id=++length;
    nodes[length]=*f; nodes[length].filename=strdup(f->filename);
    contents[length]=malloc(f->filesize+1);
    uint64_t pos=0;
    while(pos<f->filesize){
        ssize_t n=read(fd,contents[length]+pos,f->filesize-pos>262144?262144:f->filesize-pos);
        if(n<1) return -1;
        pos+=n;
        if(cb(pos,f->filesize,ctx)) return -1;
    }
    return 0;
}
int LIBMTP_Get_File_To_File_Descriptor(LIBMTP_mtpdevice_t*d,uint32_t id,int fd,LIBMTP_progressfunc_t cb,const void*ctx) {
    uint64_t size=nodes[id].filesize, pos=0;
    if(getenv("TRUNCATE_TEST")&&size>0) size--;
    while(pos<size){
        ssize_t n=write(fd,contents[id]+pos,size-pos>262144?262144:size-pos);
        if(n<1) return -1;
        pos+=n;
        if(cb(pos,size,ctx))return -1;
    }
    return 0;
}

void dropish_forget(LIBMTP_mtpdevice_t *d,uint32_t id){}

int LIBMTP_GetPartialObject(LIBMTP_mtpdevice_t*d,uint32_t id,uint64_t off,uint32_t n,unsigned char**data,unsigned int*size) {
    if (off+n>nodes[id].filesize) return -1;
    *data=malloc(n); memcpy(*data,contents[id]+off,n); *size=n; return 0;
}
int LIBMTP_BeginEditObject(LIBMTP_mtpdevice_t*d,uint32_t id){return getenv("NO_EDIT")?-1:0;}
int LIBMTP_EndEditObject(LIBMTP_mtpdevice_t*d,uint32_t id){return 0;}
int LIBMTP_SendPartialObject(LIBMTP_mtpdevice_t*d,uint32_t id,uint64_t off,unsigned char*data,unsigned int n){
    if (off+n>nodes[id].filesize) return -1;
    memcpy(contents[id]+off,data,n); return 0;
}
