/** Native-auth-owned, ephemeral own-profile restriction snapshot. Never stored in browser storage. */
export type NativeAccessSnapshot={id:string;is_suspended:boolean;suspended_until:string|null;checkedAt:number;expiresAt:number;source:"native"};
export function parseNativeAccessSnapshot(value:unknown,id:string|null,revision:number|null,now=Date.now()):NativeAccessSnapshot|null {
 if(!id||revision===null||!value||typeof value!=="object"||Array.isArray(value))return null;
 const r=value as Record<string,unknown>;const checked=r.checkedAt,expires=r.expiresAt;
 if(r.userId!==id||r.revision!==revision||typeof r.isSuspended!=="boolean"||typeof checked!=="number"||typeof expires!=="number"||!Number.isFinite(checked)||!Number.isFinite(expires)||checked>now+1000||expires<=now||expires<=checked||expires-checked>10000)return null;
 if(r.suspendedUntil!==null&&(typeof r.suspendedUntil!=="string"||!Number.isFinite(Date.parse(r.suspendedUntil))))return null;
 // A still-active suspension must never be converted into an authorized native snapshot.
 if(r.isSuspended&&(r.suspendedUntil===null||Date.parse(r.suspendedUntil as string)>now))return null;
 return {id,is_suspended:r.isSuspended,suspended_until:r.suspendedUntil as string|null,checkedAt:checked,expiresAt:expires,source:"native"};
}
