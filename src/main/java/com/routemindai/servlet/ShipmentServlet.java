package com.routemindai.servlet;

import com.google.gson.*;
import com.routemindai.config.DBConnection;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import java.time.*;
import java.util.*;

@WebServlet("/api/shipments/*")
public final class ShipmentServlet extends HttpServlet {
    private final AccessFilter.Connections database;
    public ShipmentServlet(){this(DBConnection::getConnection);}
    ShipmentServlet(AccessFilter.Connections database){this.database=database;}

    private static final long serialVersionUID = 1L;
    private static final Gson JSON = new Gson();
    private static final String LIST = """
        SELECT (to_jsonb(s)||jsonb_build_object('events',(SELECT jsonb_agg(e ORDER BY version DESC) FROM public.shipment_events e WHERE shipment_id=s.id)))::text FROM public.shipments s
        WHERE (?::bigint IS NULL OR customer_id=?) AND demo=? AND (?::bigint IS NULL OR s.id=?) ORDER BY id DESC
        """;
    private static final String EVENTS = """
        SELECT row_to_json(e)::text FROM public.shipment_events e
        WHERE shipment_id IN (SELECT id FROM public.shipments WHERE (?::bigint IS NULL OR customer_id=?) AND demo=? AND id=?) ORDER BY version DESC
        """;
    private static final Map<String, Set<String>> NEXT = Map.of(
        "Planned",Set.of("Dispatched","Cancelled"),
        "Dispatched",Set.of("In transit","Delayed","Delivered"),
        "In transit",Set.of("Delayed","Delivered"),
        "Delayed",Set.of("In transit","Delivered"));
    private static JsonObject plan(JsonObject obj,long route, double tonnes) {
        if(!obj.has("plan"))return null;
        var plan=obj.getAsJsonObject("plan");
        if(plan.getAsJsonArray("ids").size()!=1||plan.getAsJsonArray("ids").get(0).getAsLong()!=route ||
           plan.getAsJsonObject("a").get("tonnes").getAsDouble()!=tonnes)throw new IllegalArgumentException();
        var codes=plan.getAsJsonArray("codes");
        if(codes.size()!=2||!codes.get(0).getAsString().equals(plan.getAsJsonObject("a").get("from").getAsString())
            ||!codes.get(1).getAsString().equals(plan.getAsJsonObject("a").get("to").getAsString()))throw new IllegalArgumentException();
        if(plan.has("line")){
            if(!plan.has("junctions")||!plan.get("junctions").isJsonArray()||!plan.has("km")||!(plan.get("km").getAsDouble()>0))throw new IllegalArgumentException();
            var line=plan.getAsJsonArray("line");
            if(line.size()<2||line.size()!=plan.getAsJsonArray("nodeIds").size())throw new IllegalArgumentException();
            for(var point:line){
                var xy=point.getAsJsonArray();
                if(xy.size()!=2||!xy.get(0).getAsJsonPrimitive().isNumber()||!xy.get(1).getAsJsonPrimitive().isNumber()||!(Math.abs(xy.get(0).getAsDouble())<=180&&Math.abs(xy.get(1).getAsDouble())<=90))
                    throw new IllegalArgumentException();
            }
        }
        for(String k:List.of("cost","hours","km"))if(plan.has(k)&&!plan.get(k).isJsonNull()){
            double n=plan.get(k).getAsDouble();
            if(!(n>=0&&Double.isFinite(n)))throw new IllegalArgumentException();
            plan.addProperty(k,n);
        }
        return plan;
    }
    private static long seconds(double hours){
        if(!(hours>=0.001&&hours<=87600))throw new IllegalArgumentException();
        return Math.round(hours*3600);
    }
    private static void reply(HttpServletResponse res,int status,Object body)throws IOException{
        res.setStatus(status);
        res.getWriter().write(JSON.toJson(body));
    }
    private static String field(JsonObject obj,String key,int limit){
        var v=obj.get(key);
        if(v==null||!v.isJsonPrimitive())throw new IllegalArgumentException();
        String s=v.getAsString().strip();
        if(s.isBlank()||s.length()>limit||s.indexOf(0)>=0)throw new IllegalArgumentException();
        return s;
    }
    @Override protected void service(HttpServletRequest req,HttpServletResponse res)throws IOException{
        res.setContentType("application/json;charset=UTF-8");
        res.setHeader("Cache-Control","no-store");
        if(req.getAttribute("role")==null){reply(res,503,Map.of("error","Publish authentication filter"));return;}
        String path=Objects.toString(req.getPathInfo(),"");
        if(!path.matches("/?|/[1-9][0-9]*(/events)?")){
            reply(res,404,Map.of("error","Unknown shipment path"));return;
        }
        boolean events=path.endsWith("/events"), list=path.length()<2;
        boolean create=list&&req.getMethod().equals("POST");
        boolean read=req.getMethod().equals("GET");
        if(!read&&!create&&(list||!req.getMethod().equals(events?"POST":"PUT"))){
            reply(res,405,Map.of("error","Unsupported method"));return;
        }
        try{
            boolean demo="true".equals(req.getParameter("demo"));
            Long id=list?null:Long.valueOf(path.split("/")[1]);
            if(!read&&!"application/json".equalsIgnoreCase(Objects.toString(req.getContentType(),"").split(";")[0].trim()))
                throw new IllegalArgumentException();
            try(var c=database.open()){
                if(read){
                    try(var p=c.prepareStatement(events?EVENTS:LIST)){
                        p.setObject(1,req.getAttribute("customer"));p.setObject(2,req.getAttribute("customer"));
                        p.setBoolean(3,demo);p.setObject(4,id);
                        if(!events)p.setObject(5,id);
                        var rows=new JsonArray();
                        try(var rs=p.executeQuery()){
                            while(rs.next())rows.add(JsonParser.parseString(rs.getString(1)));
                        }
                        if(!list&&rows.size()==0)reply(res,404,Map.of("error","Shipment unavailable"));
                        else reply(res,200,list||events?rows:rows.get(0));
                    }
                    return;
                }
                byte[] bytes=req.getInputStream().readNBytes(4000001);
                if(bytes.length>4000000)throw new IllegalArgumentException();
                var body=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
                if(!body.isJsonObject())throw new IllegalArgumentException();
                var obj=body.getAsJsonObject();
                String priority=obj.has("priority")?field(obj,"priority",10):"Normal";
                if(!Set.of("Normal","High","Urgent").contains(priority))throw new IllegalArgumentException();
                String status="Planned", note="Created with estimated duration";
                c.setAutoCommit(false);
                int version=0;
                try{
                    if(create){
                        var dep=OffsetDateTime.parse(field(obj,"departure",40));
                        var weight=new java.math.BigDecimal(field(obj,"tonnes",16));
                        if(weight.scale()>3||weight.signum()<=0||weight.doubleValue()>1000000||dep.getYear()<1900||dep.getYear()>9999)
                            throw new IllegalArgumentException();
                        long route=Long.parseLong(field(obj,"routeId",18));
                        var pathPlan=plan(obj,route,weight.doubleValue());
                        if(pathPlan!=null){
                            if(seconds(pathPlan.get("hours").getAsDouble())!=seconds(Double.parseDouble(field(obj,"hours",32))))throw new IllegalArgumentException();
                            try(var endpoints=c.prepareStatement("""
                                SELECT 1 FROM public.routes r JOIN public.ports a ON a.port_id=r.source_port_id
                                JOIN public.ports b ON b.port_id=r.destination_port_id
                                WHERE r.route_id=? AND a.port_code=? AND b.port_code=?
                                """)){
                                endpoints.setLong(1,route);
                                endpoints.setString(2,pathPlan.getAsJsonArray("codes").get(0).getAsString());
                                endpoints.setString(3,pathPlan.getAsJsonArray("codes").get(1).getAsString());
                                try(var rs=endpoints.executeQuery()){if(!rs.next())throw new IllegalArgumentException();}
                            }
                        }
                        var itemId=obj.has("itemId")?UUID.fromString(field(obj,"itemId",36)):null;
                        if(itemId!=null){
                            // Acquire FOR UPDATE lock BEFORE inserting into shipments to prevent
                            // FK FOR KEY SHARE -> trigger FOR UPDATE lock-upgrade deadlocks (40P01).
                            try(var lockItem=c.prepareStatement("SELECT 1 FROM public.inventory_items WHERE id=? FOR UPDATE")){
                                lockItem.setObject(1,itemId);
                                try(var rs=lockItem.executeQuery()){
                                    if(!rs.next()){c.rollback();reply(res,409,Map.of("error","Check cargo, origin and stock unit (tonnes)"));return;}
                                }
                            }
                        }
                        try(var p=c.prepareStatement("""
                            INSERT INTO public.shipments(route_id,cargo,tonnes,departure,eta,item_id,request_id,priority,demo,plan)
                            SELECT route_id,?,?,?,?,?,?,?,?,?::jsonb FROM public.routes
                            WHERE route_id=? AND is_active AND source_port_id<>destination_port_id RETURNING id
                            """)){
                            p.setString(1,field(obj,"cargo",120));p.setBigDecimal(2,weight);
                            p.setObject(3,dep);p.setObject(4,dep.plusSeconds(seconds(Double.parseDouble(field(obj,"hours",32)))));
                            p.setObject(5,itemId);
                            p.setObject(6,obj.has("requestId")?UUID.fromString(field(obj,"requestId",36)):null);
                            p.setString(7,priority);p.setBoolean(8,demo);p.setString(9,Objects.toString(pathPlan,null));p.setLong(10,route);
                            try(var rs=p.executeQuery()){
                                if(!rs.next())throw new IllegalArgumentException();
                                id=rs.getLong(1);
                            }
                        }
                    }else{
                        version=Integer.parseInt(field(obj,"version",9))+1;
                        note=field(obj,"note",300);
                        String action=obj.has("action")?field(obj,"action",16):"status";
                        try(var lock=c.prepareStatement("SELECT * FROM public.shipments WHERE id=? AND version=? AND demo=? FOR UPDATE")){
                            lock.setLong(1,id);lock.setInt(2,version-1);lock.setBoolean(3,demo);
                            try(var row=lock.executeQuery()){
                                if(!row.next()||!NEXT.containsKey(row.getString("status"))){
                                    c.rollback();reply(res,409,Map.of("error","Refresh stale, missing or closed shipment"));return;
                                }
                                status=row.getString("status");
                                var departure=row.getObject("departure",OffsetDateTime.class);
                                var eta=row.getObject("eta",OffsetDateTime.class);
                                String snapshot=row.getString("plan");
                                if(action.equals("status")){
                                    String target=field(obj,"status",16);
                                    if(!NEXT.get(status).contains(target)){
                                        c.rollback();reply(res,409,Map.of("error","Invalid transition from "+status));return;
                                    }
                                    status=target;
                                }else if(action.equals("reroute")){
                                    var revised=plan(obj,row.getLong("route_id"),row.getDouble("tonnes"));
                                    if(snapshot==null||revised==null||!revised.has("line")||
                                        !JsonParser.parseString(snapshot).getAsJsonObject().get("codes").equals(revised.get("codes")))
                                        throw new IllegalArgumentException();
                                    snapshot=revised.toString();
                                    eta=row.getObject("departure",OffsetDateTime.class).plusSeconds(seconds(revised.get("hours").getAsDouble()));
                                    note="Rerouting approved · "+note;
                                    if(note.length()>300)throw new IllegalArgumentException();
                                }else if(!action.equals("edit")||!status.equals("Planned"))throw new IllegalArgumentException();
                                if(!action.equals("edit"))priority=row.getString("priority");
                                else if(obj.has("departure")){
                                    var changed=OffsetDateTime.parse(field(obj,"departure",40));
                                    if(changed.getYear()<1900||changed.getYear()>9999)throw new IllegalArgumentException();
                                    eta=changed.plus(Duration.between(departure,eta));
                                    departure=changed;
                                    if(snapshot!=null){
                                        var saved=JsonParser.parseString(snapshot).getAsJsonObject();
                                        saved.getAsJsonObject("a").addProperty("departure",departure.toString());
                                        saved.remove("arrival");
                                        snapshot=saved.toString();
                                    }
                                }
                                try(var p=c.prepareStatement("UPDATE public.shipments SET status=?,version=version+1,priority=?,plan=?::jsonb,eta=?,departure=? WHERE id=?")){
                                    p.setString(1,status);p.setString(2,priority);p.setString(3,snapshot);p.setObject(4,eta);p.setObject(5,departure);p.setLong(6,id);p.executeUpdate();
                                }
                            }
                        }
                    }
                    try(var event=c.prepareStatement("INSERT INTO public.shipment_events(shipment_id,version,status,note) VALUES (?,?,?,?)")){
                        event.setLong(1,id);event.setInt(2,version);event.setString(3,status);event.setString(4,note);
                        event.executeUpdate();
                    }
                    c.commit();
                }catch(Exception e){c.rollback();throw e;}
                reply(res,create?201:200,Map.of("id",id,"version",version));
            }
        }catch(JsonParseException|IllegalArgumentException|DateTimeException|IllegalStateException|NullPointerException|ClassCastException|UnsupportedOperationException ex){
            reply(res,400,Map.of("error","Invalid shipment input"));
        }catch(SQLException ex){
            String msg=switch(Objects.toString(ex.getSQLState(),"")){
                case "23505" -> "Duplicate submission. Refresh shipments.";
                case "P1001","23503" -> "Check cargo, origin and stock unit (tonnes)";
                case "P1002" -> "Insufficient stock or incompatible destination SKU";
                case "40P01","40001" -> "Concurrent stock update conflict. Please retry.";
                default -> null;
            };
            reply(res,msg==null?503:409,Map.of("error",msg==null?"Shipment database unavailable":msg));
        }catch(Exception ex){
            reply(res,503,Map.of("error","Shipment database unavailable"));
        }
    }
}