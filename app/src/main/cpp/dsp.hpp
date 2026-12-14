#pragma once
#include <algorithm>
#include <array>
#include <cmath>
#include <complex>
#include <cstdint>
#include <cstring>

namespace resonance {
constexpr int bands = 31, channels = 8;
constexpr double pi = 3.141592653589793;
struct Coeff {
    double b0=1,b1=0,b2=0,a1=0,a2=0;
    static Coeff make(int type,double hz,double gain,double q,double rate) {
        const double w=2*pi*std::clamp(hz,20.,rate*.485)/rate;
        const double a=std::pow(10.,gain/40),c=std::cos(w),k=std::sin(w)/(2*std::clamp(q,.1,16.));
        const double t=2*std::sqrt(a)*k, p=a+1, m=a-1;
        auto norm=[](double b0,double b1,double b2,double a0,double a1,double a2) {
            return Coeff{b0/a0,b1/a0,b2/a0,a1/a0,a2/a0};
        };
        switch(type) {
            case 1: return norm(a*(p-m*c+t),2*a*(m-p*c),a*(p-m*c-t),p+m*c+t,-2*(m+p*c),p+m*c-t);
            case 2: return norm(a*(p+m*c+t),-2*a*(m+p*c),a*(p+m*c-t),p-m*c+t,2*(m-p*c),p-m*c-t);
            case 3: return norm((1-c)/2,1-c,(1-c)/2,1+k,-2*c,1-k);
            case 4: return norm((1+c)/2,-1-c,(1+c)/2,1+k,-2*c,1-k);
            case 5: return norm(k,0,-k,1+k,-2*c,1-k);
            case 6: return norm(1,-2*c,1,1+k,-2*c,1-k);
            case 7: return norm(1-k,-2*c,1+k,1+k,-2*c,1-k);
            default:return norm(1+k*a,-2*c,1-k*a,1+k/a,-2*c,1-k/a);
        }
    }
    double response(double w) const {
        const auto z=std::polar(1.,-w);
        return std::abs((b0+b1*z+b2*z*z)/(1.+a1*z+a2*z*z));
    }
};
struct Filter {
    Coeff c;
    double z1[channels]{},z2[channels]{};
    double tick(double x,int ch) {
        const double y=c.b0*x+z1[ch];
        z1[ch]=c.b1*x-c.a1*y+z2[ch];
        z2[ch]=c.b2*x-c.a2*y;
        return y;
    }
};
struct Bank {
    Filter filters[bands];
    int n=0;
    double gain=1,width=1,balance=0;
    bool limit=false;
    void configure(const float* data,int size,double rate) {
        *this=Bank{};
        if(size<4) return;
        gain=std::pow(10.,data[0]/20.);
        width=data[1];balance=data[2];limit=data[3]>0;
        for(int i=4;i+3<size && n<bands;i+=4) {
            if(data[i+1]>=rate*.5 || (data[i]<=2 && data[i+2]==0)) continue;
            filters[n++].c=Coeff::make(int(data[i]),data[i+1],data[i+2],data[i+3],rate);
        }
    }
    void frame(const int16_t* in,double* out,int nc) {
        for(int ch=0;ch<nc;ch++) {
            double x=in[ch]*gain;
            for(int b=0;b<n;b++) x=filters[b].tick(x,ch);
            out[ch]=x;
        }
        if(nc==2) {
            double mid=(out[0]+out[1])*.5,side=(out[0]-out[1])*.5*width;
            out[0]=(mid+side)*std::min(1.,1.-balance);
            out[1]=(mid-side)*std::min(1.,1.+balance);
        }
        if(limit) for(int ch=0;ch<nc;ch++) {
            const double peak=std::abs(out[ch]);
            if(peak>28000.) out[ch]=std::copysign(28000.+4700.*std::tanh((peak-28000.)/4700.),out[ch]);
        }
    }
};
// Two independent filter states avoid interpolating poles across dissimilar filters.
struct Engine {
    Bank current,prior;
    int rate,nc,remaining=0,length;
    bool ready=false;
    explicit Engine(int rate,int nc):rate(rate),nc(nc),length(std::max(1,rate/50)) {}
    void set(const float* data,int size) {
        prior=current;
        current.configure(data,size,rate);
        remaining=ready?length:0;
        ready=true;
    }
    void process(const int16_t* in, int16_t* out,int frames) {
        double a[channels]{},b[channels]{};
        for(int i=0;i<frames;i++,in+=nc,out+=nc) {
            current.frame(in,a,nc);
            if(remaining) {
                prior.frame(in,b,nc);
                double f=double(remaining--)/length;
                for(int ch=0;ch<nc;ch++) a[ch]+=f*(b[ch]-a[ch]);
            }
            for(int ch=0;ch<nc;ch++) out[ch]=int16_t(std::lrint(std::clamp(a[ch],-32768.,32767.)));
        }
    }
};
}
