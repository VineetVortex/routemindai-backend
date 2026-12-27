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
        boolean create=req.getMethod().equals("POST");
        try(var c=DBConnection.getConnection()){
            if(req.getMethod().equals("GET")){
                try(var p=c.prepareStatement("SELECT row_to_json(i)::text FROM public.inventory_items i ORDER BY warehouse,sku");
                    var rs=p.executeQuery()){
                    var rows=new JsonArray();
                    while(rs.next())rows.add(JsonParser.parseString(rs.getString(1)));
                    reply(res,200,rows);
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
            int stock=Integer.parseInt(field(obj,"stock",10)), reorder=Integer.parseInt(field(obj,"reorder",10));
            String price=field(obj,"price",15);
            if(stock<0||reorder<0||!price.matches("[0-9]{1,12}([.][0-9]{1,2})?"))throw new IllegalArgumentException();
            String sql=create?
                "INSERT INTO public.inventory_items(product,sku,warehouse,stock,reorder,price) VALUES (?,?,?,?,?,?) RETURNING id":
                "UPDATE public.inventory_items SET product=?,sku=?,warehouse=?,stock=?,reorder=?,price=?,version=version+1 WHERE id=? AND version=? RETURNING id";
            try(var p=c.prepareStatement(sql)){
                p.setString(1,field(obj,"product",100));
                p.setString(2,field(obj,"sku",100));
                p.setString(3,field(obj,"warehouse",100));
                p.setInt(4,stock);p.setInt(5,reorder);p.setBigDecimal(6,new java.math.BigDecimal(price));
                if(!create){
                    p.setObject(7,UUID.fromString(field(obj,"id",36)));
                    p.setInt(8,Integer.parseInt(field(obj,"version",9)));
                }
                try(var rs=p.executeQuery()){
                    if(rs.next())reply(res,create?201:200,Map.of("id",rs.getString(1)));
                    else reply(res,409,Map.of("error","Refresh stale item"));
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