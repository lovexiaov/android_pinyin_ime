#include <cstdio>
#include <cstring>
#include <string>
#include "pinyinime.h"
using namespace ime_pinyin;
std::string u8(char16* b){ std::string o; for(int j=0;b[j];j++){unsigned c=b[j];
  if(c<0x80)o+=(char)c; else if(c<0x800){o+=(char)(0xC0|(c>>6));o+=(char)(0x80|(c&0x3F));}
  else{o+=(char)(0xE0|(c>>12));o+=(char)(0x80|((c>>6)&0x3F));o+=(char)(0x80|(c&0x3F));}} return o; }
int main(){
  im_open_decoder("app/src/main/res/raw/dict_pinyin.dat","/tmp/probe_userdict.dat");
  im_set_fuzzy_mask(511);
  struct { const char* py; const char* expect; } cases[] = {
    {"zhongyao","重要"},{"chongxin","重新"},{"chongfu","重复"},{"zhongliang","重量"},
    {"yinhang","银行"},{"hanglie","行列"},{"xingdong","行动"},{"hangye","行业"},
    {"kuaile","快乐"},{"yinyue","音乐"},{"chabie","差别"},{"chuchai","出差"},
    {"cenci","参差"},{"shuzi","数字"},{"shuxi","熟悉"},{"xuelinlin","血淋淋"},
    {"xieyelinlin","血淋淋"},{"weile","为了"},{"zuowei","作为"},{"zhangde","长得"},
    {"dimian","地面"},{"deli","得力"},{"zhaoji","着急"},{"zhaohuo","着火"},
    {"zhaolu","着陆"},{"liaojie","了解"},{"liaojie","了结"},{"baopian","薄片"},
    {"bohe","薄荷"},{"jizhua","鸡爪"},{"zhaoya","爪牙"},{"huomian","和面"},
    {"heqi","和气"},{"changduan","长短"},{"zhangda","长大"},{"nihao","你好"},
    {"woxiang","我想"},{"shenme","什么"},{"shijie","世界"},
  };
  int top1=0, top3=0, n=sizeof(cases)/sizeof(cases[0]);
  for(int i=0;i<n;i++){
    im_reset_search(); im_search(cases[i].py,strlen(cases[i].py));
    char16 b[128]; std::string hit="(none)"; int pos=-1;
    for(int k=0;k<8;k++){
      if(!im_get_candidate(k,b,128)) break;
      std::string s=u8(b);
      if(pos<0 && s==cases[i].expect){ pos=k; hit=s; }
    }
    if(pos==0) top1++;
    if(pos>=0 && pos<3) top3++;
    if(pos<0) printf("MISS %-12s expect=%s\n",cases[i].py,cases[i].expect);
    else if(pos>0) printf("RANK%d %-12s expect=%s\n",pos,cases[i].py,cases[i].expect);
  }
  printf("Top-1 %d/%d (%.1f%%)  Top-3 %d/%d (%.1f%%)\n",top1,n,100.0*top1/n,top3,n,100.0*top3/n);
}
