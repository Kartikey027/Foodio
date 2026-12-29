// Read-only local smoke check. Run after publishing a restaurant.
const base = "http://localhost:8091/api/v1/";
async function get(path){
 const response=await fetch(base+path)
 if(!response.ok)throw Error(path+" returned "+response.status)
 return response.json()
}
const [entry]=await get("restaurants")
if(!entry)throw Error("Publish a restaurant with an available dish first")
const menu="restaurants/"+entry.id
await get(menu)
for(const url of ["restaurants", menu]){
 const times=[]
 await Promise.all(Array.from({length:4},async()=>{
 for(let i=0;i<10;i++){
 const start=performance.now()
 await get(url)
 times.push(performance.now()-start)
 }
 }))
 times.sort((a,b)=>a-b)
 console.log(url.split("/").length===1?"Search":"Menu",times.length,"requests, p95",Math.round(times[37]),"ms")
}
