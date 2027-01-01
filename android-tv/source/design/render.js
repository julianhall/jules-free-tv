const {chromium}=require('playwright');(async()=>{const b=await chromium.launch();const p=await b.newPage({viewport:{width:1200,height:700}});
await p.goto('file://'+__dirname+'/art.html');await p.evaluate(()=>document.fonts.ready);const r=__dirname+'/../app/src/main/res/';
for(const [s,f] of [['#banner','drawable-xhdpi/banner.png'],['#word','drawable-xhdpi/wordmark.png'],['#icon','drawable-xhdpi/ic_fg.png']])await p.locator(s).screenshot({path:r+f,omitBackground:true});
await p.evaluate(()=>{const e=document.querySelector('#icon');e.style.background='#0C1A1C';e.style.borderRadius='80px'});await p.locator('#icon').screenshot({path:r+'mipmap-xxxhdpi/ic_launcher.png',omitBackground:true});
await b.close()})()
