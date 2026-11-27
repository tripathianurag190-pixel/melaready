"""Optional real browser smoke test. Requires playwright + local Chromium. Synthetic data only."""
import os,re
from unittest.mock import patch
from test_public_help import PublicHelpTests
from playwright.sync_api import sync_playwright, expect

def main():
    t=PublicHelpTests('test_end_to_end_and_isolation');t.setUp()
    try:
        with sync_playwright() as p:
            b=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
            public=b.new_page(viewport={'width':390,'height':844});owner=b.new_page();staff=b.new_page();errors=[]
            for page in (public,owner,staff):page.on('pageerror',lambda e:errors.append(str(e)))
            def signin(page,who):
                page.goto(t.url+'/help-desk?event='+t.eid);page.locator('#email').fill(who+'@example.test');page.locator('#password').fill('StrongPass123');page.locator('#loginForm button').click();expect(page.locator('#assigned')).to_be_visible()
            signin(owner,'owner');owner.locator('#ownerPassword').fill('StrongPass123');owner.locator('#unlockForm button').click();expect(owner.locator('#qr')).to_be_visible()
            signin(staff,'staff');expect(staff.locator('#foundTraining')).to_be_visible()
            public.goto(t.url+'/help?key='+t.key);expect(public.locator('#demo')).to_be_visible();public.locator('#fillDemo').click();public.locator('#startForm button.full').click();expect(public.locator('#otpForm')).to_be_visible();code=re.search(r'TRAINING OTP: (\d{6})',public.locator('#notice').inner_text()).group(1)
            public.locator('#otp').fill(code);public.locator('#otpForm button.full').click();expect(public.locator('#myCases')).to_be_visible();public.locator('#family').click();public.locator('#personName').fill('Demo Child');public.locator('#age').fill('8');public.locator('#familyFields .clockFace button').filter(has_text=re.compile(r'^11$')).click();public.locator('#familyFields .minute').select_option('30');public.locator('#description').fill('Fictional: blue shirt near entry gate');expect(public.locator('#chars')).to_have_text(str(len('Fictional: blue shirt near entry gate'))+'/150')
            public.screenshot(path='melaready_v091_public_form.png',full_page=True)
            public.locator('#caseForm button.full').click();expect(public.locator('#cases')).to_contain_text('OPEN');owner.locator('#refresh').click();expect(owner.locator('#ownerCases')).to_contain_text('Demo Child');owner.screenshot(path='melaready_v091_owner_dashboard.png',full_page=True)
            owner.locator('#ownerCases select').select_option(t.staff_id);owner.get_by_role('button',name='Assign staff',exact=True).click();expect(owner.locator('#ownerCases')).to_contain_text('ASSIGNED');expect(staff.locator('#assignedList')).to_contain_text('ASSIGNED',timeout=12000);staff.get_by_role('button',name='Acknowledge assignment',exact=True).click();expect(staff.locator('#assignedList')).to_contain_text('ACKNOWLEDGED');expect(staff.locator('#assignedList')).not_to_contain_text('Demo Child');expect(owner.get_by_role('button',name='Resolve after verified follow-up')).to_be_visible(timeout=12000);owner.once('dialog',lambda d:d.accept());owner.get_by_role('button',name='Resolve after verified follow-up').click();expect(owner.locator('#ownerCases')).to_contain_text('RESOLVED');expect(public.locator('#cases')).to_contain_text('RESOLVED',timeout=12000)
            staff.locator('#foundName').fill('Demo Person');staff.locator('#foundAge').fill('7');staff.locator('.clockFace button').filter(has_text=re.compile(r'^12$')).click();staff.locator('.minute').select_option('15');staff.locator('#foundDesc').fill('Fictional training intake');staff.locator('#foundForm button[type=submit], #foundForm button:not([type])').last.click();expect(staff.locator('#notice')).to_contain_text('Training intake saved');owner.locator('#refresh').click();expect(owner.locator('#ownerCases')).to_contain_text('Found person (training)')
            assert not errors,errors
            b.close();print('BROWSER PASS: public mobile OTP, family form, owner detail, staff assignment/ack, resolution, visitor timeline, found-person intake; no JavaScript errors.')
    finally:t.tearDown()
if __name__=='__main__':main()
