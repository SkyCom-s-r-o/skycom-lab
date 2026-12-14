// Real measured depth only. Matrices are column-major (WebXR / Three.js).
// WebXR depth is axial distance from the camera plane, NOT Euclidean ray length.
export function worldPoint(u,v,depth,invProjection,world,out){
 if(!Number.isFinite(depth)||depth<=0)return false;
 const a=2*u-1,b=1-2*v,c=-1;
 const x=invProjection[0]*a+invProjection[4]*b+invProjection[8]*c+invProjection[12];
 const y=invProjection[1]*a+invProjection[5]*b+invProjection[9]*c+invProjection[13];
 const z=invProjection[2]*a+invProjection[6]*b+invProjection[10]*c+invProjection[14];
 if(!Number.isFinite(z)||Math.abs(z)<1e-8)return false;
 const k=-depth/z,px=x*k,py=y*k,pz=-depth;
 out[0]=world[0]*px+world[4]*py+world[8]*pz+world[12];
 out[1]=world[1]*px+world[5]*py+world[9]*pz+world[13];
 out[2]=world[2]*px+world[6]*py+world[10]*pz+world[14];
 return Number.isFinite(out[0])&&Number.isFinite(out[1])&&Number.isFinite(out[2]);
}
export class VoxelCloud{
 constructor(capacity=200000,voxel=.05){
  if(!Number.isInteger(capacity)||capacity<=0||!Number.isFinite(voxel)||voxel<=0)throw Error('Invalid cloud settings');
  this.capacity=capacity;this.voxel=voxel;this.xyz=new Float32Array(capacity*3);this.cells=new Set();this.count=0;this.min=[Infinity,Infinity,Infinity];this.max=[-Infinity,-Infinity,-Infinity];
 }
 add(x,y,z){
  if(this.count>=this.capacity||!Number.isFinite(x)||!Number.isFinite(y)||!Number.isFinite(z))return false;
  const key=Math.floor(x/this.voxel)+','+Math.floor(y/this.voxel)+','+Math.floor(z/this.voxel);
  if(this.cells.has(key))return false;
  this.cells.add(key);const i=this.count++*3;this.xyz[i]=x;this.xyz[i+1]=y;this.xyz[i+2]=z;
  this.min[0]=Math.min(this.min[0],x);this.min[1]=Math.min(this.min[1],y);this.min[2]=Math.min(this.min[2],z);
  this.max[0]=Math.max(this.max[0],x);this.max[1]=Math.max(this.max[1],y);this.max[2]=Math.max(this.max[2],z);return true;
 }
 clear(voxel=this.voxel){
  if(!Number.isFinite(voxel)||voxel<=0)throw Error('Invalid voxel size');
  this.voxel=voxel;this.cells.clear();this.count=0;this.min.fill(Infinity);this.max.fill(-Infinity);
 }
 // Binary little-endian PLY in metres, XYZ only; no invented RGB or faces.
 plyParts(){
  const header='ply\nformat binary_little_endian 1.0\ncomment SKYCOM Spatial Scanner - WebXR local coordinates in meters\ncomment estimated surface points; no RGB camera colors\nelement vertex '+this.count+'\nproperty float x\nproperty float y\nproperty float z\nend_header\n';
  const bytes=new ArrayBuffer(this.count*12),view=new DataView(bytes);
  for(let i=0;i<this.count*3;i++)view.setFloat32(i*4,this.xyz[i],true);
  return [header,bytes];
 }
}
