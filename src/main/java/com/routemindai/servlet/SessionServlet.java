package com.routemindai.servlet;

import com.google.gson.*;
import com.routemindai.config.DBConnection;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.*;
import java.util.*;
import static com.routemindai.servlet.AccessFilter.fail;

@WebServlet("/api/session")
public final class SessionServlet extends HttpServlet {
    private final AccessFilter.Connections database;
    public SessionServlet(){this(DBConnection::getConnection);}
    SessionServlet(AccessFilter.Connections database){this.database=database;}

    private static final long serialVersionUID=1L;
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse res)throws IOException{
        var s=req.getSession(false);
        var data=new JsonObject();
        data.addProperty("role",(String)req.getAttribute("role"));
        data.addProperty("username",(String)req.getAttribute("username"));
        if(s!=null)data.addProperty("csrf",(String)s.getAttribute("csrf"));
        res.getWriter().write(data.toString());
    }
    @Override protected void doDelete(HttpServletRequest req,HttpServletResponse res){
        var s=req.getSession(false);
        if(s!=null)s.invalidate();
        res.setStatus(204);
    }
    @Override protected void doPost(HttpServletRequest req,HttpServletResponse res)throws IOException{
        if(!"GUEST".equals(req.getAttribute("role"))){fail(res,403,"Login unavailable");return;}
        byte[] bytes=req.getInputStream().readNBytes(4097);
        if(bytes.length>4096){fail(res,400,"Invalid login");return;}
        try(var c=database.open();var p=c.prepareStatement("SELECT id,salt,password_hash FROM public.rma_users WHERE username=? AND enabled")){
            var body=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            p.setString(1,body.get("username").getAsString());
            var password=body.get("password").getAsString().toCharArray();
            try(var rs=p.executeQuery()){
                boolean found=rs.next();
                byte[] candidate=Accounts.derive(password,found?rs.getBytes(2):new byte[16]);
                if(!found||!MessageDigest.isEqual(candidate,rs.getBytes(3))){fail(res,401,"Invalid login");return;}
                var old=req.getSession(false);
                if(old!=null)old.invalidate();
                var session=req.getSession(true);
                session.setMaxInactiveInterval(1800);
                session.setAttribute("uid",rs.getLong(1));
                session.setAttribute("csrf",UUID.randomUUID().toString());
                res.setStatus(204);
            }
        }catch(RuntimeException e){fail(res,400,"Invalid login");}
        catch(Exception e){fail(res,503,"Login unavailable");}
    }
}
