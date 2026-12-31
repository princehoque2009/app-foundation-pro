/** Bound even a queued auth/client request; cancellation alone is not enough when
 * a transport ignores its AbortSignal. No credentials or response body logged. */
export class StartupRequestError extends Error {
  constructor(message: string, readonly retryable = false) { super(message); this.name = "StartupRequestError"; }
}
export const retryStartup = (failures: number, error: unknown) => failures < 1 && error instanceof StartupRequestError && error.retryable;
export const retryStartupDelay = () => 250;
export const startupHttpError = (status: number | undefined, message: string) => new StartupRequestError(message, !status || status === 408 || status === 429 || status >= 500);
export async function startupDeadline<T>(outer: AbortSignal | undefined, ms: number, run: (signal: AbortSignal) => PromiseLike<T>): Promise<T> {
  const controller=new AbortController();let rejectDeadline:(e:Error)=>void=()=>{};
  const deadline=new Promise<never>((_,reject)=>{rejectDeadline=reject;});
  const cancelled=()=>{controller.abort();rejectDeadline(new StartupRequestError("Request cancelled"));};
  if(outer?.aborted)cancelled();else outer?.addEventListener("abort",cancelled,{once:true});
  const timer=setTimeout(()=>{controller.abort();rejectDeadline(new StartupRequestError("Prangon took too long to respond",true));},ms);
  try{return await Promise.race([Promise.resolve().then(()=>{if(controller.signal.aborted)throw new StartupRequestError("Request cancelled");return run(controller.signal);}),deadline]);}
  finally{clearTimeout(timer);outer?.removeEventListener("abort",cancelled);}
}
