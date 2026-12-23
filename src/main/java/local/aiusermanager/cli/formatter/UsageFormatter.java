package local.aiusermanager.cli.formatter;

import local.aiusermanager.providers.codex.account.AccountSession;
import local.aiusermanager.providers.codex.usage.UsageModels.*;

public final class UsageFormatter {
    public String format(AccountSession session) {
        AccountSession.Snapshot s = session.snapshot();
        StringBuilder out = new StringBuilder("ACCOUNT: ").append(session.alias()).append(" [").append(session.id(),0,8).append("]\n");
        out.append("Account information\n  Connection: ").append(session.isProcessAlive()?"Online":"Offline")
                .append("\n  Initialization: ").append(session.isInitialized()?"Initialized":"Unavailable").append('\n');
        if (session.initializationError()!=null) out.append("  Error: ").append(session.initializationError()).append('\n');
        AccountInfo a=s.account(); out.append("Subscription\n  Authentication: ").append(a==null?unavailable(s.accountError(),"account/read response unavailable"):a.authenticated()?"Available":"Unavailable (account not authenticated)")
                .append("\n  Plan: ").append(a==null?unavailable(s.accountError(),"account/read response unavailable"):field(a.planType())).append('\n');
        out.append("Rate limits\n"); RateLimits r=s.rateLimits();
        if(r==null||r.primaryView()==null) out.append("  Primary: ").append(unavailable(s.rateLimitsError(),"missing or null rateLimits field")).append('\n'); else appendLimit(out,"  ",r.primaryView());
        if(r!=null) r.byLimitId().forEach((id,limit)-> { if(r.primaryView()==null||!id.equals(r.primaryView().limitId())) appendLimit(out,"  Bucket "+id+": ",limit); });
        out.append("Token usage\n"); TokenUsage t=s.tokenUsage();
        if(t==null) out.append("  ").append(unavailable(s.tokenUsageError(),"account/usage/read response unavailable")).append('\n'); else {
            out.append("  Lifetime tokens: ").append(field(t.lifetimeTokens())).append("\n  Peak daily tokens: ").append(field(t.peakDailyTokens()))
                    .append("\n  Longest turn (seconds): ").append(field(t.longestRunningTurnSeconds())).append("\n  Current streak (days): ").append(field(t.currentStreakDays()))
                    .append("\n  Longest streak (days): ").append(field(t.longestStreakDays())).append('\n');
            out.append("Daily usage\n"); if(t.dailyBuckets()==null) out.append("  Unavailable (dailyUsageBuckets is null or missing)\n"); else for(var day:t.dailyBuckets()) out.append("  ").append(value(day.startDate())).append(": ").append(field(day.tokens())).append(" tokens\n");
        }
        appendError(out,"account/read",s.accountError()); appendError(out,"rateLimits/read",s.rateLimitsError()); appendError(out,"usage/read",s.tokenUsageError());
        return out.toString();
    }
    private void appendLimit(StringBuilder out,String prefix,RateLimit limit) {
        out.append(prefix).append(value(limit.limitName()==null?limit.limitId():limit.limitName())).append('\n');
        appendWindow(out,"    Primary",limit.primary()); appendWindow(out,"    Secondary",limit.secondary());
    }
    private void appendWindow(StringBuilder out,String title,Window w) { out.append(title).append(": "); if(w==null) out.append("Unavailable (field is null or missing)\n"); else out.append(field(w.usedPercent())+"% used; window "+field(w.windowDurationMinutes())+" minutes; reset epoch "+field(w.resetsAtEpochSeconds())).append('\n'); }
    private void appendError(StringBuilder out,String endpoint,String error) { if(error!=null) out.append("Warning (").append(endpoint).append("): ").append(error).append('\n'); }
    private String value(Object v) { return v==null?"Unavailable":v.toString(); }
    private String field(Object v) { return v==null?"Unavailable (field is null or missing)":v.toString(); }
    private String unavailable(String error,String fallback) { return error==null?"Unavailable ("+fallback+")":"Unavailable ("+error+")"; }
}
