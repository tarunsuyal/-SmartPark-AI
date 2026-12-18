INSERT INTO parking_locations(name,address) VALUES ('Campus Garage','Dehradun'),('City Centre','Dehradun');
INSERT INTO parking_floors(location_id,level_no,label) VALUES (1,0,'Ground'),(1,1,'First'),(2,0,'Ground');
INSERT INTO parking_slots(floor_id,code,category)
SELECT f.id,concat(s.prefix,LPAD(n.seq,2,'0')),s.kind FROM parking_floors f
CROSS JOIN (SELECT 'C' prefix,'COMPACT' kind,8 qty UNION ALL SELECT 'L','LARGE',4 UNION ALL SELECT 'M','MOTORCYCLE',4) s
JOIN (SELECT 1 seq UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8) n ON n.seq<=s.qty
ORDER BY f.id,s.prefix,n.seq;
INSERT INTO camera_sources(floor_id,code) VALUES(1,'Campus gate');
