#include "dsp.hpp"
#include <jni.h>
using namespace resonance;
#define JNI(name) extern "C" JNIEXPORT
JNI(init) jlong JNICALL Java_app_resonance_Dsp_create(JNIEnv*,jobject,jint rate,jint nc) {
    if(nc<1 || nc>channels || rate<1000) return 0;
    return reinterpret_cast<jlong>(new Engine(rate,nc));
}
JNI(close) void JNICALL Java_app_resonance_Dsp_destroy(JNIEnv*,jobject,jlong ptr) {
    delete reinterpret_cast<Engine*>(ptr);
}
JNI(process) void JNICALL Java_app_resonance_Dsp_process(JNIEnv* env,jobject,jlong ptr,
        jobject src,jint start,jobject dst,jint size,jfloatArray changed) {
    auto engine=reinterpret_cast<Engine*>(ptr);
    if(!engine || size<=0 || start<0 || start+int64_t(size)>env->GetDirectBufferCapacity(src)
        || size>env->GetDirectBufferCapacity(dst) || size%(2*engine->nc)) return;
    auto input=static_cast<uint8_t*>(env->GetDirectBufferAddress(src));
    auto output=static_cast<int16_t*>(env->GetDirectBufferAddress(dst));
    if(!input || !output) return;
    if(changed) {
        float buf[4+4*bands]{};
        int len=std::min<int>(sizeof(buf)/sizeof(float),env->GetArrayLength(changed));
        env->GetFloatArrayRegion(changed,0,len,buf);
        engine->set(buf,len);
    }
    engine->process(reinterpret_cast<int16_t*>(input+start),output,size/(2*engine->nc));
}
JNI(response) jfloatArray JNICALL Java_app_resonance_Dsp_curve(JNIEnv* env,jobject,jfloatArray data,jint rate) {
    float buf[4+4*bands]{},values[201]{};
    int len=std::min<int>(sizeof(buf)/sizeof(float),env->GetArrayLength(data));
    env->GetFloatArrayRegion(data,0,len,buf);
    Bank bank;
    bank.configure(buf,len,rate);
    for(int i=0;i<=200;i++) {
        const auto w=2*pi*std::min(rate*.49,20.*std::pow(1000.,i/200.))/rate;
        double mag=bank.gain;
        for(int j=0;j<bank.n;j++) mag*=bank.filters[j].c.response(w);
        values[i]=20*std::log10(std::max(1e-8,mag));
    }
    auto out=env->NewFloatArray(201);
    env->SetFloatArrayRegion(out,0,201,values);
    return out;
}
