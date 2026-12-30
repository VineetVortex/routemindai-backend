package com.routemindai.servlet;

import com.routemindai.config.DBConnection;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

// Standalone JDBC integration test with servlet doubles and connection-local tables.
public final class AccessCheck {
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},handler));
    }
    private final Map<String,Object> sessionData=new HashMap<>();
    private final HttpSession session=proxy(HttpSession.class,(o,m,a)->switch(m.getName()){
        case "setAttribute" -> sessionData.put((String)a[0],a[1]);
        case "getAttribute" -> sessionData.get(a[0]);
        case "invalidate" -> {sessionData.clear();yield null;}
        default -> null;
    });
    private AccessFilter filter;
    private SessionServlet login;
    private ShipmentServlet jobs;
    private String request(String method,String path,String body,int expected,boolean csrf)throws Exception{
        var attrs=new HashMap<String,Object>();
        var input=new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        var req=proxy(HttpServletRequest.class,(o,m,a)->switch(m.getName()){
            case "getRemoteAddr" -> "127.0.0.1";
            case "getMethod" -> method;
            case "getServletPath" -> path;
            case "getSession" -> session;
            case "setAttribute" -> attrs.put((String)a[0],a[1]);
            case "getAttribute" -> attrs.get(a[0]);
            case "getHeader" -> switch((String)a[0]){
                case "X-RouteMind" -> "login";
                case "X-CSRF-Token" -> csrf?sessionData.get("csrf"):null;
                default -> null;
            };
            case "getInputStream" -> new ServletInputStream(){
                public int read(){return input.read();}
                public boolean isFinished(){return input.available()==0;}
                public boolean isReady(){return true;}
                public void setReadListener(ReadListener l){}
            };
            default -> null;
        });
        int[] status={200};
        var out=new StringWriter();
        var res=proxy(HttpServletResponse.class,(o,m,a)->{
            if(m.getName().equals("setStatus"))status[0]=(int)a[0];
            return m.getName().equals("getWriter")?new PrintWriter(out):null;
        });
        filter.doFilter(req,res,(r,s)->{
            if(path.equals("/api/session")){
                if(method.equals("POST"))login.doPost(req,res);
                else login.doDelete(req,res);
            }else if(method.equals("GET")&&path.equals("/api/shipments"))jobs.service(req,res);
            else res.setStatus(204);
        });
        if(status[0]!=expected)throw new AssertionError(path+" expected "+expected+" got "+status[0]);
        return out.toString();
    }
    private void check(Connection c)throws Exception{
        c.setAutoCommit(false);
        try(var st=c.createStatement()){
            st.execute("CREATE TEMP TABLE rma_users (LIKE public.rma_users)");
            st.execute("CREATE TEMP TABLE shipments (id bigint, demo boolean, customer_id bigint)");
            st.execute("CREATE TEMP TABLE shipment_events (shipment_id bigint, version int)");
            st.execute("INSERT INTO pg_temp.shipments VALUES (1,false,4),(2,false,null)");
        }
        AccessFilter.Connections db=()->proxy(Connection.class,(o,m,a)->{
            if(m.getName().equals("close"))return null;
            if(m.getName().equals("prepareStatement"))a[0]=a[0].toString().replace("public.","pg_temp.");
            return m.invoke(c,a);
        });
        filter=new AccessFilter(db);login=new SessionServlet(db);jobs=new ShipmentServlet(db);
        String password=UUID.randomUUID().toString();
        int id=0;
        for(String role:List.of("ADMIN","LOGISTICS_MANAGER","WAREHOUSE_MANAGER","CUSTOMER")){
            byte[] salt=new byte[16];new java.security.SecureRandom().nextBytes(salt);
            try(var p=c.prepareStatement("INSERT INTO pg_temp.rma_users VALUES(?,?,?,?,?,true,now())")){
                p.setInt(1,++id);p.setString(2,role);p.setString(3,role);p.setBytes(4,salt);p.setBytes(5,Accounts.derive(password.toCharArray(),salt));p.executeUpdate();
            }
            request("GET","/api/shipments","",401,false);
            request("POST","/api/session","{\"username\":\"ADMIN\",\"password\":\"incorrect\"}",401,false);
            request("POST","/api/session","{\"username\":\""+role+"\",\"password\":\""+password+"\"}",204,false);
            request("POST","/api/inventory","",403,false);
            request("POST","/api/inventory","",id==1||id==3?204:403,true);
            request("POST","/api/shipments","",id<=2?204:403,true);
            var rows=com.google.gson.JsonParser.parseString(request("GET","/api/shipments","",200,true)).getAsJsonArray();
            if(rows.size()!=(id==4?1:2)||id==4&&rows.get(0).getAsJsonObject().get("id").getAsInt()!=1)throw new AssertionError("Ownership");
            request("DELETE","/api/session","",204,true);
            request("GET","/api/shipments","",401,false);
            System.out.println("PASS "+role);
        }
    }
    public static void main(String[] args)throws Exception{
        try(var c=DBConnection.getConnection()){
            try{new AccessCheck().check(c);}finally{c.rollback();}
        }
    }
}
