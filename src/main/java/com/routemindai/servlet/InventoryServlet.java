package com.routemindai.servlet;

import com.google.gson.*;
import com.routemindai.config.DBConnection;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import java.util.*;

@WebServlet("/api/inventory")
public final class InventoryServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final Gson JSON = new Gson();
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
        boolean create=req.getMethod().equals("POST");
        try(var c=DBConnection.getConnection()){
            if(req.getMethod().equals("GET")){
                try(var p=c.prepareStatement("SELECT (to_jsonb(i)||jsonb_build_object('movements',(SELECT jsonb_agg(m ORDER BY id DESC) FROM public.stock_movements m WHERE m.item_id=i.id)))::text FROM public.inventory_items i WHERE demo=? ORDER BY warehouse,sku")){
                    p.setBoolean(1,"true".equals(req.getParameter("demo")));
                    try(var rs=p.executeQuery()){
                    var rows=new JsonArray();
                    while(rs.next())rows.add(JsonParser.parseString(rs.getString(1)));
                    reply(res,200,rows);
                    }
                }
                return;
            }
            if(!create&&!req.getMethod().equals("PUT")){
                reply(res,405,Map.of("error","Unsupported method"));return;
            }
            byte[] bytes=req.getInputStream().readNBytes(8193);
            if(bytes.length>8192||!"application/json".equalsIgnoreCase(Objects.toString(req.getContentType(),"").split(";")[0].trim()))
                throw new IllegalArgumentException();
            var body=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
            if(!body.isJsonObject())throw new IllegalArgumentException();
            var obj=body.getAsJsonObject();
            boolean demo="true".equals(req.getParameter("demo"));
            String unit=obj.has("unit")?field(obj,"unit",5):"units";
            String warehouse=field(obj,"warehouse",100);
            if(demo && !warehouse.startsWith("DEMO/"))warehouse="DEMO/"+warehouse;
            if(warehouse.length()>100||warehouse.toUpperCase(Locale.ROOT).startsWith("DEMO/")!=demo||!Set.of("units","t").contains(unit))throw new IllegalArgumentException();
            var stock=new java.math.BigDecimal(field(obj,"stock",17));
            int reorder=Integer.parseInt(field(obj,"reorder",10));
            String price=field(obj,"price",15);
            if(stock.signum()<0||stock.scale()>3||stock.precision()-stock.scale()>13||reorder<0||!price.matches("[0-9]{1,12}([.][0-9]{1,2})?"))throw new IllegalArgumentException();
            String sql=create?
                "INSERT INTO public.inventory_items(product,sku,warehouse,stock,reorder,price,unit,demo) VALUES (?,?,?,?,?,?,?,?) RETURNING id":
                "UPDATE public.inventory_items SET product=?,sku=?,warehouse=?,stock=?,reorder=?,price=?,version=version+1 WHERE unit=? AND demo=? AND id=? AND version=? AND (NOT EXISTS(SELECT 1 FROM public.shipments WHERE item_id=inventory_items.id) OR (product=? AND sku=? AND warehouse=?)) RETURNING id";
            try(var p=c.prepareStatement(sql)){
                p.setString(1,field(obj,"product",100));
                p.setString(2,field(obj,"sku",100));
                p.setString(3,warehouse);
                p.setBigDecimal(4,stock);p.setInt(5,reorder);p.setBigDecimal(6,new java.math.BigDecimal(price));
                p.setString(7,unit);p.setBoolean(8,demo);
                if(!create){
                    p.setString(11,field(obj,"product",100));p.setString(12,field(obj,"sku",100));p.setString(13,warehouse);
                    p.setObject(9,UUID.fromString(field(obj,"id",36)));
                    p.setInt(10,Integer.parseInt(field(obj,"version",9)));
                }
                try(var rs=p.executeQuery()){
                    if(rs.next())reply(res,create?201:200,Map.of("id",rs.getString(1)));
                    else reply(res,409,Map.of("error","Refresh stale item or keep linked cargo and warehouse unchanged"));
                }
            }
        }catch(JsonParseException|IllegalArgumentException ex){
            reply(res,400,Map.of("error","Invalid inventory input"));
        }catch(SQLException ex){
            if("23505".equals(ex.getSQLState()))reply(res,409,Map.of("error","Duplicate SKU in warehouse"));
            else reply(res,503,Map.of("error","Inventory database unavailable"));
        }catch(Exception ex){
            reply(res,503,Map.of("error","Inventory connection unavailable"));
        }
    }
}