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
    private static final long serialVersionUID = 1L;
    private static final Gson JSON = new Gson();
    private static final String LIST = """
        SELECT row_to_json(s)::text FROM public.shipments s
        WHERE (?::bigint IS NULL OR s.id=?) ORDER BY id DESC
        """;
    private static final String EVENTS = """
        SELECT row_to_json(e)::text FROM public.shipment_events e
        WHERE shipment_id=? ORDER BY version DESC
        """;
    private static final String ADD = """
        INSERT INTO public.shipments(route_id,cargo,tonnes,departure,eta)
        SELECT route_id,?,?,?,? FROM public.routes
        WHERE route_id=? AND is_active AND source_port_id<>destination_port_id
        RETURNING id, version
        """;
    private static final String UPDATE = """
        UPDATE public.shipments SET status=?,version=version+1
        WHERE id=? AND version=? AND status NOT IN ('Delivered','Cancelled')
        RETURNING id, version
        """;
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
            Long id=list?null:Long.valueOf(path.split("/")[1]);
            if(!read&&!"application/json".equalsIgnoreCase(Objects.toString(req.getContentType(),"").split(";")[0].trim()))
                throw new IllegalArgumentException();
            try(var c=DBConnection.getConnection()){
                if(read){
                    try(var p=c.prepareStatement(events?EVENTS:LIST)){
                        p.setObject(1,id);
                        if(!events)p.setObject(2,id);
                        var rows=new JsonArray();
                        try(var rs=p.executeQuery()){
                            while(rs.next())rows.add(JsonParser.parseString(rs.getString(1)));
                        }
                        if(!list&&rows.size()==0)reply(res,404,Map.of("error","Shipment unavailable"));
                        else reply(res,200,list||events?rows:rows.get(0));
                    }
                    return;
                }
                byte[] bytes=req.getInputStream().readNBytes(8193);
                if(bytes.length>8192)throw new IllegalArgumentException();
                var body=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
                if(!body.isJsonObject())throw new IllegalArgumentException();
                var obj=body.getAsJsonObject();
                String status=create?"Planned":field(obj,"status",16);
                String note=create?"Created with user-estimated duration":field(obj,"note",300);
                if(!Set.of("Planned","Dispatched","In transit","Delayed","Delivered","Cancelled").contains(status))
                    throw new IllegalArgumentException();
                c.setAutoCommit(false);
                int version;
                try(var p=c.prepareStatement(create?ADD:UPDATE)){
                    if(create){
                        var dep=OffsetDateTime.parse(field(obj,"departure",40));
                        double hours=Double.parseDouble(field(obj,"hours",16));
                        double tonnes=Double.parseDouble(field(obj,"tonnes",16));
                        if(!(hours>=0.001&&hours<=87600&&tonnes>0&&tonnes<=1000000&&dep.getYear()>=1900&&dep.getYear()<=9999))
                            throw new IllegalArgumentException();
                        p.setString(1,field(obj,"cargo",120));
                        p.setDouble(2,tonnes);
                        p.setObject(3,dep);
                        p.setObject(4,dep.plusSeconds(Math.round(hours*3600)));
                        p.setLong(5,Long.parseLong(field(obj,"routeId",18)));
                    }else{
                        p.setString(1,status);p.setLong(2,id);
                        p.setInt(3,Integer.parseInt(field(obj,"version",9)));
                    }
                    try(var rs=p.executeQuery()){
                        if(!rs.next()){
                            c.rollback();
                            reply(res,409,Map.of("error","Inactive route, missing, closed or outdated shipment"));return;
                        }
                        id=rs.getLong(1);version=rs.getInt(2);
                    }
                    try(var event=c.prepareStatement("INSERT INTO public.shipment_events(shipment_id,version,status,note) VALUES (?,?,?,?)")){
                        event.setLong(1,id);event.setInt(2,version);event.setString(3,status);event.setString(4,note);
                        event.executeUpdate();
                    }
                    c.commit();
                }catch(Exception e){c.rollback();throw e;}
                reply(res,create?201:200,Map.of("id",id,"version",version));
            }
        }catch(JsonParseException|IllegalArgumentException|DateTimeException ex){
            reply(res,400,Map.of("error","Invalid shipment input"));
        }catch(Exception ex){
            reply(res,503,Map.of("error","Shipment database unavailable"));
        }
    }
}