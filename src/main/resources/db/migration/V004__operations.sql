BEGIN;
ALTER TABLE public.inventory_items
 ALTER COLUMN stock TYPE numeric(16,3),
 ADD COLUMN reserved numeric(16,3) NOT NULL DEFAULT 0 CHECK(reserved>=0),
 ADD COLUMN unit text NOT NULL DEFAULT 'units' CHECK(unit IN ('units','t')),
 ADD COLUMN demo boolean NOT NULL DEFAULT false;
ALTER TABLE public.shipments
 ADD COLUMN item_id uuid REFERENCES public.inventory_items(id),
 ADD COLUMN request_id uuid UNIQUE,
 ADD COLUMN plan jsonb CHECK(jsonb_typeof(plan)='object'),
 ADD COLUMN priority text NOT NULL DEFAULT 'Normal' CHECK(priority IN ('Normal','High','Urgent')),
 ADD COLUMN demo boolean NOT NULL DEFAULT false,
 ADD COLUMN created_at timestamptz;
ALTER TABLE public.shipments ALTER COLUMN created_at SET DEFAULT now();
CREATE INDEX shipments_route_status ON public.shipments(route_id,status);
CREATE INDEX shipments_item ON public.shipments(item_id);
CREATE TABLE public.stock_movements(
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 item_id uuid NOT NULL REFERENCES public.inventory_items(id),
 shipment_id bigint REFERENCES public.shipments(id),
 available_delta numeric(16,3) NOT NULL, reserved_delta numeric(16,3) NOT NULL,
 reason text NOT NULL, recorded_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(shipment_id,reason)
);
CREATE INDEX stock_history ON public.stock_movements(item_id,id);
CREATE FUNCTION public.log_stock() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
 change numeric := NEW.stock-coalesce(OLD.stock,0);
 held numeric := NEW.reserved-coalesce(OLD.reserved,0);
BEGIN
 IF TG_OP='INSERT' OR change<>0 OR held<>0 THEN
  INSERT INTO public.stock_movements(item_id,shipment_id,available_delta,reserved_delta,reason)
  VALUES(NEW.id,nullif(current_setting('rma.shipment',true),'')::bigint,change,held,
   coalesce(nullif(current_setting('rma.reason',true),''),'Stock entry'));
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER inventory_history AFTER INSERT OR UPDATE ON public.inventory_items
 FOR EACH ROW EXECUTE FUNCTION public.log_stock();
CREATE FUNCTION public.move_cargo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
 item public.inventory_items%ROWTYPE;
 origin text; dest text;
 prefix text := CASE WHEN NEW.demo THEN 'DEMO/' ELSE '' END;
BEGIN
 IF NEW.item_id IS NULL OR NEW.status IS NOT DISTINCT FROM OLD.status OR NEW.status IN ('In transit','Delayed') THEN RETURN NEW; END IF;
 SELECT prefix||s.port_code,prefix||d.port_code INTO origin,dest FROM public.routes r
 JOIN public.ports s ON s.port_id=r.source_port_id JOIN public.ports d ON d.port_id=r.destination_port_id WHERE r.route_id=NEW.route_id;
 SELECT * INTO item FROM public.inventory_items WHERE id=NEW.item_id FOR UPDATE;
 IF NOT FOUND OR item.unit<>'t' OR item.demo<>NEW.demo OR item.warehouse<>origin OR item.product<>NEW.cargo OR NEW.tonnes<>round(NEW.tonnes,3)
 THEN RAISE EXCEPTION 'Incompatible stock' USING ERRCODE='P1001'; END IF;
 PERFORM set_config('rma.shipment',NEW.id::text,true);
 PERFORM set_config('rma.reason',NEW.status,true);
 CASE NEW.status
 WHEN 'Planned' THEN
  UPDATE public.inventory_items SET stock=stock-NEW.tonnes,reserved=reserved+NEW.tonnes,version=version+1 WHERE id=item.id AND stock>=NEW.tonnes;
 WHEN 'Dispatched','Cancelled' THEN
  UPDATE public.inventory_items SET stock=stock+CASE WHEN NEW.status='Cancelled' THEN NEW.tonnes ELSE 0 END,
   reserved=reserved-NEW.tonnes,version=version+1 WHERE id=item.id AND reserved>=NEW.tonnes;
 WHEN 'Delivered' THEN
  INSERT INTO public.inventory_items AS target(product,sku,warehouse,stock,reorder,price,unit,demo)
  VALUES(item.product,item.sku,dest,NEW.tonnes,item.reorder,item.price,'t',NEW.demo)
  ON CONFLICT(lower(warehouse),lower(sku)) DO UPDATE SET stock=target.stock+excluded.stock,version=target.version+1
  WHERE target.unit='t' AND target.product=excluded.product AND target.demo=excluded.demo;
 END CASE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Stock conflict' USING ERRCODE='P1002'; END IF;
 PERFORM set_config('rma.shipment','',true);
 PERFORM set_config('rma.reason','',true);
 RETURN NEW;
END $$;
CREATE TRIGGER shipment_stock AFTER INSERT OR UPDATE OF status ON public.shipments
 FOR EACH ROW EXECUTE FUNCTION public.move_cargo();
COMMIT;
