import XCTest
@testable import HandyTools

/// 10 Dec: business cards as the camera reads them — title words found on real cards, degrees kept with the name, and
/// the company matched to the email address (tom@blueoceanrealty.com → "BLUE OCEAN" + "REALTY"; never a person's own name).
final class CardReadingTests: XCTestCase {
    func testNameTitleCompany() {
        do { let c = DataGrab.card("JOHN SMITH\nSenior Account Executive\nACME CORPORATION\n123 Market Street, Suite 400\nSan Francisco, CA 94105\nT 415.555.0132  M 415.555.0199\njohn.smith@acme.com\nwww.acme.com"); XCTAssertEqual(c.name, "JOHN SMITH"); XCTAssertEqual(c.title, "Senior Account Executive"); XCTAssertEqual(c.company, "ACME CORPORATION") }
        do { let c = DataGrab.card("Priya Raman, PhD\nDirector of Research\nNorthwind Labs\npriya@northwindlabs.io | +1 (646) 555-0144\nnorthwindlabs.io"); XCTAssertEqual(c.name, "Priya Raman, PhD"); XCTAssertEqual(c.title, "Director of Research"); XCTAssertEqual(c.company, "Northwind Labs") }
        do { let c = DataGrab.card("Dr. Maria Garcia\nPediatric Dentist\nSmile Bright Dental Clinic\n4500 Oak Ave, Austin, TX 78701\n(512) 555-0170\nmaria@smilebright.com"); XCTAssertEqual(c.name, "Dr. Maria Garcia"); XCTAssertEqual(c.title, "Pediatric Dentist"); XCTAssertEqual(c.company, "Smile Bright Dental Clinic") }
        do { let c = DataGrab.card("BLUE OCEAN\nREALTY\nTom Becker\nRealtor®\nCell: 305-555-0123\ntom@blueoceanrealty.com"); XCTAssertEqual(c.name, "Tom Becker"); XCTAssertEqual(c.title, "Realtor®"); XCTAssertEqual(c.company, "BLUE OCEAN REALTY") }
        do { let c = DataGrab.card("Kenji Watanabe\nwatanabe@tanaka-design.jp\nTanaka Design Studio\nCreative Director\n+81 3-5555-0101"); XCTAssertEqual(c.name, "Kenji Watanabe"); XCTAssertEqual(c.title, "Creative Director"); XCTAssertEqual(c.company, "Tanaka Design Studio") }
        do { let c = DataGrab.card("Sarah O'Connor\nFounder & CEO\nBrightPath\nsarah@brightpath.co\nlinkedin.com/in/sarahoconnor"); XCTAssertEqual(c.name, "Sarah O'Connor"); XCTAssertEqual(c.title, "Founder & CEO"); XCTAssertEqual(c.company, "BrightPath") }
        do { let c = DataGrab.card("Henrietta Mitchell\nCreative Director\nStudio\nSalford\n12 Chapel Street\nSalford M3 5JZ\n+44 161 496 0732\nhenrietta@studiosalford.co.uk\nwww.studiosalford.co.uk"); XCTAssertEqual(c.name, "Henrietta Mitchell"); XCTAssertEqual(c.title, "Creative Director"); XCTAssertEqual(c.company, "Studio Salford") }
        do { let c = DataGrab.card("Rajesh Kumar\nSenior Sales Manager\nBrightline Logistics Pvt Ltd\n4th Floor, Nirlon Park\nMumbai 400063\n+91 98201 45678\nrajesh.kumar@brightline.in\nbrightline.in"); XCTAssertEqual(c.name, "Rajesh Kumar"); XCTAssertEqual(c.title, "Senior Sales Manager"); XCTAssertEqual(c.company, "Brightline Logistics Pvt Ltd") }
        do { let c = DataGrab.card("Ana Lucía Ortega\nAttorney at Law\nOrtega & Vidal Abogados\nCalle de Serrano 41\n28001 Madrid\n+34 912 345 678\naortega@ortegavidal.es\nortegavidal.es"); XCTAssertEqual(c.name, "Ana Lucía Ortega"); XCTAssertEqual(c.title, "Attorney at Law"); XCTAssertEqual(c.company, "Ortega & Vidal Abogados") }
        do { let c = DataGrab.card("Wei Zhang\nLead Engineer\nNorthwind Robotics Inc.\n500 Howard Street, Suite 300\nSan Francisco, CA 94105\n(415) 555-0199\nwei@northwindrobotics.com\nnorthwindrobotics.com"); XCTAssertEqual(c.name, "Wei Zhang"); XCTAssertEqual(c.title, "Lead Engineer"); XCTAssertEqual(c.company, "Northwind Robotics Inc.") }
        do { let c = DataGrab.card("Olivia Brennan\nRealtor\nPrairie Home Realty\n1520 Ogden Ave\nNaperville, IL 60540\n630-555-0142\nolivia@prairiehome.com\nwww.prairiehome.com"); XCTAssertEqual(c.name, "Olivia Brennan"); XCTAssertEqual(c.title, "Realtor"); XCTAssertEqual(c.company, "Prairie Home Realty") }
        do { let c = DataGrab.card("Dr. Samuel Okafor\nDental Surgeon\nBright Smile Clinic\n12 Admiralty Way\nLekki, Lagos\n+234 803 555 0101\ns.okafor@brightsmile.ng\nbrightsmile.ng"); XCTAssertEqual(c.name, "Dr. Samuel Okafor"); XCTAssertEqual(c.title, "Dental Surgeon"); XCTAssertEqual(c.company, "Bright Smile Clinic") }
        do { let c = DataGrab.card("Priya Natarajan\nSenior Product Designer\nLumen Studio Inc.\n+1 (415) 555-0142\npriya@lumenstudio.com\nwww.lumenstudio.com"); XCTAssertEqual(c.name, "Priya Natarajan"); XCTAssertEqual(c.title, "Senior Product Designer"); XCTAssertEqual(c.company, "Lumen Studio Inc.") }
        do { let c = DataGrab.card("JANE R. DOE\nSenior Product Manager\nACME ROBOTICS INC\n+1 (312) 555-0147\njane.doe@acme.io"); XCTAssertEqual(c.name, "JANE R. DOE"); XCTAssertEqual(c.title, "Senior Product Manager"); XCTAssertEqual(c.company, "ACME ROBOTICS INC") }
        do { let c = DataGrab.card("Jane Doe\nPhotographer\njane@janedoe.com\nwww.janedoe.com"); XCTAssertEqual(c.name, "Jane Doe"); XCTAssertEqual(c.title, "Photographer"); XCTAssertEqual(c.company, "") }
        XCTAssertEqual(DataGrab.card("Sarah O'Connor\nFounder & CEO\nBrightPath\nsarah@brightpath.co\nlinkedin.com/in/sarahoconnor\nbrightpath.co").website, "brightpath.co", "the company site before a LinkedIn profile")
    }

    /// Layouts from the card lab (30 Nov) where the company sits above the name: the name is the person, not more company.
    func testCompanyAboveTheName() {
        let a = DataGrab.card("STUDIO SALFORD\nHenrietta Mitchell\nCreative Director\n+44 161 496 0732\nhenrietta@studiosalford.co.uk\nwww.studiosalford.co.uk\n12 Chapel Street\nSalford M3 5JZ")
        XCTAssertEqual(a.name, "Henrietta Mitchell"); XCTAssertEqual(a.company, "STUDIO SALFORD"); XCTAssertEqual(a.website, "www.studiosalford.co.uk")
        XCTAssertEqual(a.address, "12 Chapel Street Salford M3 5JZ")
        let b = DataGrab.card("BRIGHTLINE LOGISTICS PVT LTD\nRajesh Kumar\nSenior Sales Manager\n+91 98201 45678\nrajesh.kumar@brightline.in\nbrightline.in\n4th Floor, Nirlon Park\nMumbai 400063")
        XCTAssertEqual(b.name, "Rajesh Kumar"); XCTAssertEqual(b.company, "BRIGHTLINE LOGISTICS PVT LTD"); XCTAssertEqual(b.title, "Senior Sales Manager")
        XCTAssertEqual(b.address, "4th Floor, Nirlon Park Mumbai 400063")
    }

    /// 21 Dec, Manan's cards: social handles read as names, slogans and a template's own filler read as the company.
    func testHandlesSlogansAndFillerAreNeverANameOrACompany() {
        let a = DataGrab.card("sarah_designs\nSarah O'Connor\nInterior Designer\nQuality you can trust\n@sarahdesigns\nInstagram: sarah.designs\n+1 312 555 0147\nsarah.oconnor@gmail.com")
        XCTAssertEqual(a.name, "Sarah O'Connor"); XCTAssertEqual(a.company, ""); XCTAssertEqual(a.title, "Interior Designer")
        let b = DataGrab.card("COMPANY NAME\nYOUR SLOGAN HERE\nMarcus Webb\nSales Manager\n+1 630 555 0101\nmarcus.webb@northpeak.com")
        XCTAssertEqual(b.name, "Marcus Webb"); XCTAssertEqual(b.company, "")
        let c = DataGrab.card("BrightPath\nBUILDING BETTER HOMES SINCE 1998\nTom Reyes\nProject Manager\nfacebook.com/brightpathhomes\ntom@brightpath.co\nwww.brightpath.co")
        XCTAssertEqual(c.name, "Tom Reyes"); XCTAssertEqual(c.company, "BrightPath"); XCTAssertEqual(c.website, "www.brightpath.co")
        let d = DataGrab.card("Green Valley\nAmit Desai\nConsultant\namit.desai@outlook.com\n+91 98201 45678")
        XCTAssertEqual(d.name, "Amit Desai", "the line that agrees with the email address is the person")
        let e = DataGrab.card("@studio.lumen\nlumen_studio\nPhotographer\nmaria.lopez@gmail.com\n+34 912 345 678")
        XCTAssertEqual(e.name, "Maria Lopez", "spelled by the address when no name is printed"); XCTAssertEqual(e.company, "")
        let f = DataGrab.card("Tagline Goes Here\ninfo@somewhere.com\n+1 312 555 0147"); XCTAssertEqual(f.name, ""); XCTAssertEqual(f.company, "")
        let g = DataGrab.card("Every Little Thing\nNina Park\nOwner\nnina@everylittlething.com"); XCTAssertEqual(g.company, "Every Little Thing", "a company whose name reads like a slogan")
        XCTAssertEqual(g.name, "Nina Park")
    }
}
